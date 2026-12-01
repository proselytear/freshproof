package dev.freshproof.demo;

import org.springframework.context.annotation.Profile;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@Profile({"demo", "test"})
public class IncidentCheck {
    private final DemoHttpClient http;
    private volatile long person=42,minRevision=8;
    private volatile String department="поддержка";
    private final AtomicInteger matched=new AtomicInteger();
    public IncidentCheck(DemoHttpClient http,MeterRegistry metrics) { this.http=http;metrics.gauge("incident_original_condition_met",matched); }
    public void capture(long person,long revision,String department) { this.person=person;this.minRevision=revision;this.department=department; }
    public synchronized String check() {
        dev.freshproof.canon.Card c = null;
        Integer status = null;
        try {
            var response = http.person(person);
            status = response.status();
            c = response.card();
        } catch (RuntimeException failed) {
            matched.set(0);
        }
        boolean ok=Integer.valueOf(200).equals(status) && c!=null && c.person()==person && c.revision()>=minRevision && c.department().equals(department);
        matched.set(ok?1:0);
        return "Повтор исходного GET /persons/"+person+". Условие: версия >= "+minRevision+", отдел "+department+" [параметр стенда]\n"+
            "HTTP "+(status==null?"недоступен":status)+". Ответ: "+(c==null?"нет данных":"версия "+c.revision()+", отдел "+c.department())+" [замер этого запуска]\n"+
            "итог: "+(ok?"исходное условие выполнено":"исходное условие не выполнено")+"\n"+
            "что это подтверждает / чего не подтверждает: восстановление проверено повтором запроса; метрики компонентов отдельно не считаются свидетельством\n";
    }
}
