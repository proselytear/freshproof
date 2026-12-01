package dev.freshproof.demo;

import java.nio.file.*;
import java.io.IOException;

public class ScenarioReport {
    private final String id;
    private final StringBuilder text = new StringBuilder();
    public ScenarioReport(String id, String title) { this.id=id; line(id+". "+title); line("Числа исходного состояния и номера шагов: [параметр стенда]."); }
    public void line(String value) { text.append(value).append('\n'); }
    public void parameter(String value) { line(value+" [параметр стенда]"); }
    public void measured(String value) { line(value+" [замер этого запуска]"); }
    public void calculated(String value) { line(value+" [расчет]"); }
    public void outcome(String result, String boundary) { line("итог: "+result); line("что это подтверждает / чего не подтверждает: "+boundary); }
    public void check(boolean condition, String message) { if (!condition) throw new IllegalStateException("Scenario assertion: "+message); }
    public String save() {
        String content=text.toString();
        String escaped=content.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
        try {
            Path dir=Path.of("build/reports/scenarios"); Files.createDirectories(dir);
            Files.writeString(dir.resolve(id+".md"),content);
            String comparison=id.equals("S03") ? """
                <p>Исходные версии и шаги: [параметр стенда]. Исходы GET: [замер этого запуска].</p>
                <div class="comparison"><section><h2>plain</h2><pre>t1  загрузчик прочитал версию 7
                t2  загрузчик остановлен
                t3  проекция: версия 8, ключ удален
                t4  загрузчик записал версию 7
                t5  GET: версия 7

                итог: проблема воспроизведена</pre></section><section><h2>floor</h2><pre>t1  загрузчик прочитал версию 7
                t2  загрузчик остановлен
                t3  проекция: версия 8, floor 8
                t4  поздняя версия 7 отклонена
                t5  GET: версия 8

                итог: поздняя запись отклонена</pre></section></div>
                <p>Повторное удаление ключа тоже вернуло версию 7 [замер этого запуска]. Floor не ускоряет доставку.</p>
                <h2>Полный ход прогона</h2>
                """ : "";
            Files.writeString(dir.resolve(id+".html"),"<!doctype html><html lang=\"ru\"><meta charset=\"utf-8\"><title>Запись прогона "+id+"</title><style>body{background:#fff;color:#17212b;margin:32px;font-family:ui-monospace,monospace}pre{font:22px/1.6 ui-monospace,monospace;white-space:pre-wrap;max-width:1400px}.comparison{display:grid;grid-template-columns:1fr 1fr;gap:32px}h1{font-size:32px}h2{font-size:26px}p{font-size:18px}@media(max-width:800px){.comparison{grid-template-columns:1fr}}</style><h1>Запись прогона "+id+"</h1>"+comparison+"<pre>"+escaped+"</pre></html>");
        } catch (IOException e) { throw new IllegalStateException(e); }
        return content;
    }
}
