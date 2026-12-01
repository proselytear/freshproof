package dev.freshproof.demo;

import dev.freshproof.api.CardReader;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class IncidentCheck {
    private final CardReader reader;
    private volatile long person=42,minRevision=8;
    private volatile String department="поддержка";
    private final AtomicInteger matched=new AtomicInteger();
    public IncidentCheck(CardReader reader,MeterRegistry metrics) { this.reader=reader;metrics.gauge("incident_original_condition_met",matched); }
    public void capture(long person,long revision,String department) { this.person=person;this.minRevision=revision;this.department=department; }
    public synchronized String check() {
        var c=reader.read(person);
        boolean ok=c!=null && c.revision()>=minRevision && c.department().equals(department);
        matched.set(ok?1:0);
        return "Повтор исходного GET /persons/"+person+". Условие: версия >= "+minRevision+", отдел "+department+" [параметр стенда]\n"+
            "Ответ: "+(c==null?"нет данных":"версия "+c.revision()+", отдел "+c.department())+" [замер этого запуска]\n"+
            "итог: "+(ok?"исходное условие выполнено":"исходное условие не выполнено")+"\n"+
            "что это подтверждает / чего не подтверждает: восстановление проверено повтором запроса; метрики компонентов отдельно не считаются свидетельством\n";
    }
}
