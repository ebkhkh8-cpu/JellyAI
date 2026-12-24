package com.pipin.app;

import android.content.Context;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** A bounded queue of up to 15 role-based tasks; two ONNX jobs run concurrently on phones. */
final class AgentPool {
    interface Listener { void onChanged(int queued,int running,int completed,int failed,String latest); void onResult(String result); }
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private final AtomicInteger queued=new AtomicInteger(),running=new AtomicInteger(),completed=new AtomicInteger(),failed=new AtomicInteger();
    private final Context context;
    private volatile Listener listener;
    private int outstanding=0;
    AgentPool(Context c){context=c.getApplicationContext();}
    void setListener(Listener l){listener=l;notifyState("Готов к работе");}
    synchronized int summon(String request,int count){
        int allowed=Math.max(0,Math.min(Math.min(15,count),15-outstanding));
        if(allowed==0){notifyState("Лимит 15 активных и ожидающих задач уже занят.");return 0;}
        outstanding+=allowed;queued.addAndGet(allowed);notifyState("В очередь добавлено задач: "+allowed);
        for(int i=1;i<=allowed;i++){final int id=i;executor.execute(()->{
            queued.decrementAndGet();running.incrementAndGet();notifyState("Агент "+id+" · "+role(id)+" приступил к задаче");
            try{
                JellySeaTransformerGenerator model=new JellySeaTransformerGenerator(context);
                String prompt="Ты агент Pipin. Твоя отдельная роль: "+role(id)+". Проанализируй только свою часть задачи, дай полезный проверяемый результат, не выдумывай факты и не утверждай, что выполнял действия вне чата. Запрос: "+request;
                String answer=model.generate(prompt,"fast","",null);
                if(answer==null||answer.trim().isEmpty())throw new IllegalStateException(model.getLastError());
                completed.incrementAndGet();Listener sink=listener;if(sink!=null){String result=answer.length()>1200?answer.substring(0,1200)+"…":answer;sink.onResult("Агент "+id+" · "+role(id)+"\n"+result);}notifyState("Агент "+id+" · "+role(id)+" завершил задачу.");
            }catch(Throwable e){failed.incrementAndGet();notifyState("Агент "+id+" завершился с ошибкой: "+e.getMessage());}
            finally{running.decrementAndGet();synchronized(AgentPool.this){outstanding=Math.max(0,outstanding-1);}notifyState("Агент "+id+" освобождён");}
        });}
        return allowed;
    }
    private String role(int n){String[] roles={"аналитик","проверяющий","генератор идей","критик","планировщик"};return roles[(n-1)%roles.length];}
    private void notifyState(String message){Listener l=listener;if(l!=null)l.onChanged(queued.get(),running.get(),completed.get(),failed.get(),message);}
    void shutdown(){executor.shutdownNow();}
}