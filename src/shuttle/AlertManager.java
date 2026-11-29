package shuttle;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

// 출발 전 혼잡/만차 알림 및 즐겨찾기 시간대 통합 알림 관리자
public final class AlertManager {
    public interface Sink { void notify(String title, String message, Level level); }
    public interface Forecaster { Optional<Predictor.Prediction> forecast(LocalDateTime now, LocalTime dep, Direction dir); }

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final Predictor predictor;
    private final Forecaster forecaster;
    private final Sink sink;
    private final Set<String> sent = new HashSet<>();
    private final Set<LocalTime> favoriteTimes = new HashSet<>();

    private boolean enabled = true;
    private int leadMinutes = 10;
    private Level threshold = Level.FULL;

    public AlertManager(Predictor predictor, Forecaster forecaster, Sink sink) {
        this.predictor = predictor;
        this.forecaster = forecaster;
        this.sink = sink;
    }

    public void setEnabled(boolean v) { enabled = v; }
    public void setLeadMinutes(int m) { leadMinutes = m; }
    public void setThreshold(Level l) { threshold = l; }
    public void resetSent() { sent.clear(); }

    public void setFavoriteTimes(Set<LocalTime> times) {
        favoriteTimes.clear();
        if (times != null) {
            favoriteTimes.addAll(times);
        }
    }

    public Set<LocalTime> getFavoriteTimes() {
        return Collections.unmodifiableSet(favoriteTimes);
    }

    // 프로그램 시작 또는 시연 시각 변경 시 이미 지나간 시간대는 알림에서 제외
    public void ignorePastTimes(LocalDateTime now) {
        if (now == null) return;
        LocalDate d = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();
        for (LocalTime dep : Timetable.departures(d)) {
            if (!dep.isAfter(currentTime)) {
                for (Direction dir : Direction.values()) {
                    sent.add(d + "|" + dep + "|" + dir);
                }
            }
        }
    }

    // 현재 시각 기준 미래 출발 편만 검사해 중복 없이 1회 알림 발송
    public void check(LocalDateTime now, Direction dir) {
        if (!enabled || now == null || dir == null) return;
        LocalDate d = now.toLocalDate();
        if (!Timetable.runs(d)) return;

        for (LocalTime dep : Timetable.departures(d)) {
            LocalDateTime depDateTime = LocalDateTime.of(d, dep);
            long mins = Duration.between(now, depDateTime).toMinutes();

            int minWindow = Math.max(1, leadMinutes - 5);
            if (mins <= 0 || mins < minWindow || mins > leadMinutes) continue;

            String key = d + "|" + dep + "|" + dir;
            if (sent.contains(key)) continue;

            boolean isFavorite = favoriteTimes.contains(dep);
            Optional<Predictor.Prediction> po = forecaster.forecast(now, dep, dir);
            if (po.isEmpty()) continue;

            Predictor.Prediction p = po.get();
            if (!isFavorite && !p.level().atLeast(threshold)) continue;

            sent.add(key);

            String prefix = isFavorite ? "[즐겨찾기] " : "";
            String title = prefix + dep.format(HM) + " " + dir.label + " 셔틀 (" + p.level().label + ")";
            sink.notify(title, describe(d, p, mins), p.level());
        }
    }

    // 테스트 알림 즉시 발송용 메서드
    public void sendTestAlert(LocalDateTime now, Direction dir) {
        LocalDate d = now.toLocalDate();
        LocalTime nextDep = Timetable.departures(d).stream()
                .filter(t -> t.isAfter(now.toLocalTime()))
                .findFirst()
                .orElse(LocalTime.of(8, 30));

        Predictor.Prediction p = forecaster.forecast(now, nextDep, dir)
                .orElse(new Predictor.Prediction(nextDep, dir, 36, 0.90, Level.FULL, false));
        sink.notify("[테스트] " + nextDep.format(HM) + " " + dir.label + " 셔틀 (" + p.level().label + ")",
                describe(d, p, leadMinutes), p.level());
    }

    public String describe(LocalDate date, Predictor.Prediction p, long minutesBefore) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%d분 후 출발 · 예상 수요 %d명 / 정원 %d명 (%d%%)",
                minutesBefore, Math.round(p.demand()), Timetable.CAPACITY, Math.round(p.ratio() * 100)));
        predictor.betterSlot(date, p.time(), p.dir()).ifPresent(b ->
                sb.append(String.format(" · 추천 시간대 %s (%s)", b.time().format(HM), b.level().label)));
        return sb.toString();
    }
}