package com.pipin.app;

import android.content.Context;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Up to 15 actual queued agent jobs, with two simultaneous ONNX sessions to protect mobile RAM. */
final class AgentPool {
    interface Listener { void onChanged(int queued,int running,int completed,int failed,String latest); }
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private final AtomicInteger queued=new AtomicInteger(),running=new AtomicInteger(),completed=new AtomicInteger(),failed=new AtomicInteger();
    private final Context context;
    private volatile Listener listener;
    AgentPool(Context c){context=c.getApplicationContext();}
    void setListener(Listener l){listener=l;notifyState("Готов к работе");}
    void summon(String request,int count){
        int n=Math.max(1,Math.min(15,count));
        queued.addAndGet(n);notifyState("В очередь добавлено агентов: "+n);
        for(int i=1;i<=n;i++){final int id=i;executor.execute(()->{
            queued.decrementAndGet();running.incrementAndGet();notifyState("Брадок "+id+" приступил к задаче");
            try{
                JellySeaTransformerGenerator model=new JellySeaTransformerGenerator(context);
                String prompt="Ты независимый агент Pipin. Роль: "+role(id)+". Выполни свою часть запроса кратко, не утверждай, что выполнил действия вне чата. Запрос: "+request;
                String answer=model.generate(prompt,"fast","",null);
                if(answer==null||answer.trim().isEmpty())throw new IllegalStateException(model.getLastError());
                completed.incrementAndGet();notifyState("Брадок "+id+" завершил: "+answer);
            }catch(Throwable e){failed.incrementAndGet();notifyState("Брадок "+id+" ошибка: "+e.getMessage());}
            finally{running.decrementAndGet();notifyState("Агент "+id+" завершил работу");}
        });}
    }
    private String role(int n){String[] roles={"аналитик","проверяющий","генератор идей","критик","планировщик"};return roles[(n-1)%roles.length];}
    private void notifyState(String message){Listener l=listener;if(l!=null)l.onChanged(queued.get(),running.get(),completed.get(),failed.get(),message);}
    void shutdown(){executor.shutdownNow();}
}