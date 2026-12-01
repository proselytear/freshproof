package dev.freshproof.demo;

import dev.freshproof.api.CardReader;
import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.Card;
import dev.freshproof.canon.CanonStore;
import dev.freshproof.consumer.PersonConsumer;
import dev.freshproof.outbox.OutboxRelay;
import dev.freshproof.projection.ProjectionStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.concurrent.*;

@Component
@Profile({"demo", "test"})
public class CacheRaceExperiment {
    public record Result(String mode, long loadedRevision, long appliedRevision, Long floor,
                         CardCache.Publication publication, Card answer) {
        public String transcript() {
            return "Режим " + mode + "\n" +
                "t1 загрузчик прочитал версию " + loadedRevision + "\n" +
                "t2 загрузчик остановлен\n" +
                "t3 проекция стала версией " + appliedRevision + ", floor " + floor + "\n" +
                "t4 публикация версии " + loadedRevision + ": " + publication + "\n" +
                "t5 GET отдал версию " + answer.revision() + ", отдел " + answer.department();
        }
    }

    private final CanonStore canon;
    private final ProjectionStore projection;
    private final CardCache cache;
    private final CardReader reader;
    private final OutboxRelay relay;
    private final PersonConsumer consumer;
    private final Modes modes;
    private final DemoGate gate;
    private final IncidentCheck incident;
    private final DemoHttpClient http;

    public CacheRaceExperiment(CanonStore canon, ProjectionStore projection, CardCache cache,
                               CardReader reader, OutboxRelay relay, PersonConsumer consumer, Modes modes,
                               DemoGate gate, IncidentCheck incident, DemoHttpClient http) {
        this.canon = canon;
        this.projection = projection;
        this.cache = cache;
        this.reader = reader;
        this.relay = relay;
        this.consumer = consumer;
        this.modes = modes;
        this.gate = gate;
        this.incident = incident;
        this.http = http;
    }

    /** The coordinator resets the stand before starting this experiment. */
    public Result run(ScenarioReport report, Modes.CacheMode mode) {
        modes.cache = mode;
        canon.seed(42, 6, "ACTIVE", "продажи");
        var initial = canon.change(42, "department", "продажи");
        relay.flush();
        consumer.awaitSeq(initial.seq());
        cache.invalidate(42);
        gate.hold("loader.after-projection-read");
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var loader = workers.submit(() -> reader.readObserved(42));
            try {
                gate.awaitReached("loader.after-projection-read");
                var edit = canon.change(42, "department", "поддержка");
                relay.flush();
                consumer.awaitSeq(edit.seq());
                long applied = projection.read(42).revision();
                Long floor = cache.floor(42);
                incident.capture(42, applied, "поддержка");
                if (mode == Modes.CacheMode.DELAYED_INVALIDATION) {
                    cache.awaitSecondDeletion();
                    report.parameter("Второе удаление завершено. Задержка удаления 20 мс.");
                }
                gate.release("loader.after-projection-read");
                var load = loader.get(10, TimeUnit.SECONDS);
                var response = http.person(42);
                report.check(response.status() == 200, "cache race HTTP status");
                Result result = new Result(mode.name().toLowerCase().replace('_', '-'), load.loadedRevision(),
                    applied, floor, load.publication(), response.card());
                report.measured(result.transcript());
                long expected = mode == Modes.CacheMode.FLOOR ? applied : load.loadedRevision();
                report.check(result.answer().revision() == expected, "cache race " + mode);
                report.check(load.publication() == (mode == Modes.CacheMode.FLOOR
                    ? CardCache.Publication.REJECTED : CardCache.Publication.PUBLISHED), "late publication result");
                report.outcome(mode == Modes.CacheMode.FLOOR ? "поздняя запись отклонена" : "проблема воспроизведена",
                    "floor запрещает откат после поднятия планки; скорость доставки отдельно не проверяется");
                return result;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (ExecutionException | TimeoutException e) {
                throw new IllegalStateException(e);
            } finally {
                gate.release("loader.after-projection-read");
            }
        }
    }

    public void scenario(ScenarioReport report, Runnable reset) {
        for (var mode : Modes.CacheMode.values()) {
            reset.run();
            report.comparison(run(report, mode));
        }
        cache.loseFloor(42);
        report.check(cache.get(42) == null, "unknown floor must miss");
        report.check(reader.read(42).revision() == 8 && cache.floor(42) == 8, "rebuild floor from projection");
        cache.raiseFloor(42, 7);
        report.check(cache.floor(42) == 8, "floor monotonic");
        report.measured("Потеря floor дала MISS, восстановленный floor " + cache.floor(42));
        reset.run();
        canon.seed(42, 6, "ACTIVE", "продажи");
        var initial = canon.change(42, "department", "продажи");
        relay.flush(); consumer.awaitSeq(initial.seq());
        canon.change(42, "department", "поддержка");
        report.check(reader.read(42).revision() == 7, "floor is not a delivery accelerator");
        report.measured("Канон " + canon.read(42).revision() + ", проекция " + projection.read(42).revision() +
            ", GET " + reader.read(42).revision() + ", cache_hits_below_floor " + cache.hitsBelowFloor());
        report.check(cache.hitsBelowFloor() == 0, "floor invariant");
        report.outcome("все режимы проверены", "после raiseFloor защищенный путь соблюдает планку; floor не ускоряет доставку");
    }
}
