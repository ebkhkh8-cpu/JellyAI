package com.jellyai.app;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Data-only JMOD v2 archive validator.
 * Does not execute package contents. Activation/extraction is deliberately left to
 * the installer after validation succeeds.
 */
public final class JmodPackageValidator {
    public static final String FORMAT = "jellyai.mod.v2";
    public static final long MAX_ARCHIVE_BYTES = 256L * 1024 * 1024;
    public static final long MAX_EXPANDED_BYTES = 256L * 1024 * 1024;
    public static final int MAX_ENTRIES = 256;
    private static final Set<String> ROOT_KEYS = set("format","id","name","version",
            "description","minJellyVersion","contributions","files","permissions");
    private static final Set<String> CONTRIBUTION_TYPES = set(
            "model_provider","onnx_model","theme","ui_layout","mode_profile");
    private static final Set<String> PERMISSIONS = set("network","local_model_storage");

    private JmodPackageValidator() {}

    public static final class Result {
        public final JSONObject manifest;
        public final Map<String, byte[]> entries;
        Result(JSONObject manifest, Map<String, byte[]> entries) {
            this.manifest = manifest;
            this.entries = Collections.unmodifiableMap(entries);
        }
    }

    public static Result validate(File archive) throws Exception {
        if (archive == null || !archive.isFile()) throw new IOException("JMOD file not found");
        if (archive.length() <= 0 || archive.length() > MAX_ARCHIVE_BYTES)
            throw new IOException("JMOD archive size is outside the allowed limit");

        Map<String, byte[]> entries = new LinkedHashMap<>();
        long expanded = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                if (entries.size() >= MAX_ENTRIES) throw new IOException("Too many files in JMOD");
                String path = normalizePath(entry.getName());
                if (entries.containsKey(path)) throw new IOException("Duplicate JMOD path: " + path);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int n;
                while ((n = zip.read(buffer)) != -1) {
                    expanded += n;
                    if (out.size() + n > 128L * 1024 * 1024) throw new IOException("JMOD entry is too large");
                    if (expanded > MAX_EXPANDED_BYTES) throw new IOException("Expanded JMOD is too large");
                    out.write(buffer, 0, n);
                }
                entries.put(path, out.toByteArray());
                zip.closeEntry();
            }
        }
        byte[] manifestBytes = entries.get("manifest.json");
        if (manifestBytes == null || manifestBytes.length == 0 || manifestBytes.length > 256 * 1024)
            throw new IOException("manifest.json missing or too large");
        JSONObject manifest = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
        validateManifest(manifest, entries);
        return new Result(manifest, entries);
    }

    private static void validateManifest(JSONObject m, Map<String, byte[]> entries) throws Exception {
        Iterator<String> keys = m.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!ROOT_KEYS.contains(key)) throw new IOException("Unknown manifest field: " + key);
        }
        if (!FORMAT.equals(m.optString("format"))) throw new IOException("Unsupported JMOD format");
        String id = m.optString("id", "");
        if (!id.matches("[a-z0-9][a-z0-9._-]{2,63}")) throw new IOException("Invalid mod id");
        requireText(m, "name", 64);
        requireText(m, "version", 24);
        requireText(m, "description", 300);
        requireText(m, "minJellyVersion", 24);

        JSONArray contributions = m.optJSONArray("contributions");
        if (contributions == null || contributions.length() == 0 || contributions.length() > 16)
            throw new IOException("JMOD must declare 1–16 contributions");
        Set<String> contributionIds = new HashSet<>();
        for (int i = 0; i < contributions.length(); i++) {
            JSONObject c = contributions.optJSONObject(i);
            if (c == null) throw new IOException("Invalid contribution");
            String type = c.optString("type", "");
            if (!CONTRIBUTION_TYPES.contains(type)) throw new IOException("Unsupported contribution type: " + type);
            String contributionId = c.optString("id", "");
            if (!contributionId.matches("[a-z0-9][a-z0-9._-]{1,63}") || !contributionIds.add(type + ":" + contributionId))
                throw new IOException("Invalid or duplicate contribution id");
            requireText(c, "displayName", 64);
            String config = c.optString("config", "");
            if (!config.isEmpty() && !entries.containsKey(normalizePath(config)))
                throw new IOException("Contribution config file missing: " + config);
            if ("onnx_model".equals(type) || "model_provider".equals(type)) {
                if (config.isEmpty()) throw new IOException("Model contribution requires a config file");
                JSONObject model = new JSONObject(new String(entries.get(normalizePath(config)), StandardCharsets.UTF_8));
                String modelFile = normalizePath(model.optString("modelFile", ""));
                if (!modelFile.toLowerCase(Locale.ROOT).endsWith(".onnx")) throw new IOException("Model file must use the .onnx extension");
                byte[] weights = entries.get(modelFile);
                if (weights == null || weights.length < 1024 * 1024 || weights.length > 128L * 1024 * 1024)
                    throw new IOException("Model weights must be a packaged ONNX file between 1 and 128 MiB");
                int context = model.optInt("maxContext", 512);
                int output = model.optInt("maxNewTokens", 384);
                if (context < 16 || context > 512 || output < 16 || output > 384)
                    throw new IOException("Model context/output limits are outside the supported range");
                Iterator<String> modelKeys = model.keys();
                Set<String> allowedModelKeys = set("modelFile","maxContext","maxNewTokens","description");
                while (modelKeys.hasNext()) if (!allowedModelKeys.contains(modelKeys.next()))
                    throw new IOException("Unknown model config field");
            } else if ("mode_profile".equals(type)) {
                if (config.isEmpty()) throw new IOException("Mode profile requires a config file");
                JSONObject mode = new JSONObject(new String(entries.get(normalizePath(config)), StandardCharsets.UTF_8));
                String style = mode.optString("style", "neutral");
                int output = mode.optInt("maxNewTokens", 384);
                if (!set("neutral","concise","creative","study","formal","code","brainstorm","direct","security_research").contains(style) || output < 16 || output > 384)
                    throw new IOException("Mode profile settings exceed supported limits");
                Iterator<String> modeKeys = mode.keys();
                Set<String> allowedModeKeys = set("style","maxNewTokens","description");
                while (modeKeys.hasNext()) if (!allowedModeKeys.contains(modeKeys.next()))
                    throw new IOException("Unknown mode config field");
            }
        }

        JSONArray files = m.optJSONArray("files");
        if (files == null || files.length() > MAX_ENTRIES) throw new IOException("Invalid files list");
        Set<String> declared = new HashSet<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) throw new IOException("Invalid file declaration");
            String path = normalizePath(f.optString("path", ""));
            String expected = f.optString("sha256", "").toLowerCase(Locale.ROOT);
            byte[] data = entries.get(path);
            if (data == null) throw new IOException("Declared file missing: " + path);
            if (!expected.matches("[a-f0-9]{64}")) throw new IOException("Invalid SHA-256 for " + path);
            if (!expected.equals(sha256(data))) throw new IOException("SHA-256 mismatch: " + path);
            if (!declared.add(path)) throw new IOException("Duplicate file declaration: " + path);
        }
        for (int i = 0; i < contributions.length(); i++) {
            JSONObject c = contributions.optJSONObject(i);
            if (c == null) continue;
            String type = c.optString("type", "");
            if (!"onnx_model".equals(type) && !"model_provider".equals(type)) continue;
            JSONObject model = new JSONObject(new String(entries.get(normalizePath(c.optString("config"))), StandardCharsets.UTF_8));
            String modelFile = normalizePath(model.optString("modelFile", ""));
            if (!declared.contains(modelFile)) throw new IOException("Model weights must have a SHA-256 file declaration: " + modelFile);
        }

        JSONArray permissions = m.optJSONArray("permissions");
        if (permissions == null || permissions.length() > PERMISSIONS.size())
            throw new IOException("Invalid permissions list");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < permissions.length(); i++) {
            String p = permissions.optString(i, "");
            if (!PERMISSIONS.contains(p) || !seen.add(p)) throw new IOException("Unsupported or duplicate permission: " + p);
        }
    }

    private static String normalizePath(String raw) throws IOException {
        if (raw == null || raw.isEmpty() || raw.length() > 240 || raw.startsWith("/") ||
                raw.startsWith("\\") || raw.indexOf('\\') >= 0 || raw.indexOf(':') >= 0)
            throw new IOException("Unsafe archive path");
        String[] parts = raw.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part))
                throw new IOException("Unsafe archive path: " + raw);
        }
        return raw;
    }

    private static String sha256(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder out = new StringBuilder(64);
        for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
    }

    private static void requireText(JSONObject object, String key, int max) throws IOException {
        String value = object.optString(key, "").trim();
        if (value.isEmpty() || value.length() > max) throw new IOException("Invalid manifest field: " + key);
    }

    private static Set<String> set(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }
}
