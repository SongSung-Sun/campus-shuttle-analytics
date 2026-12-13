package shuttle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// 과거 이력, 외부 CSV 실측 집계, 날씨, 학사일정을 종합해 셔틀버스 혼잡도를 예측하는 엔진
public class Predictor {

    public record Prediction(
            LocalTime time,
            Direction dir,
            double demand,
            double ratio,
            Level level,
            boolean live
    ) {}

    private final HistoryRepository repo;
    private final WeatherService weather;

    public Predictor(HistoryRepository repo, WeatherService weather) {
        this.repo = repo;
        this.weather = weather;
    }

    public Optional<Prediction> predict(LocalDate date, LocalTime time, Direction dir) {
        if (date == null || time == null || dir == null) return Optional.empty();
        if (!Timetable.runs(date)) return Optional.empty();

        // 1순위: 사용자가 CSV로 불러온 실측 집계 데이터가 있으면 최우선 반영
        Double csvDemand = HistoryDataPanel.getImportedDemand(dir, time);
        if (csvDemand != null) {
            double demand = Math.max(1.0, csvDemand);
            double ratio = demand / Timetable.CAPACITY;
            return Optional.of(new Prediction(time, dir, demand, ratio, Level.of(ratio), true));
        }

        List<UsageRecord> history = repo.find(dir, time);
        DayOfWeek targetDow = date.getDayOfWeek();
        boolean targetIsWeekend = (targetDow == DayOfWeek.SATURDAY || targetDow == DayOfWeek.SUNDAY);

        double weightedSum = 0.0;
        double weightTotal = 0.0;

        for (UsageRecord r : history) {
            DayOfWeek recDow = r.date().getDayOfWeek();
            boolean recIsWeekend = (recDow == DayOfWeek.SATURDAY || recDow == DayOfWeek.SUNDAY);
            if (targetIsWeekend != recIsWeekend) continue;

            double w = 1.0;
            if (recDow == targetDow) w += 2.0;
            if (r.date().equals(date)) w += 4.0;

            weightedSum += r.demand() * w;
            weightTotal += w;
        }

        double demand = (weightTotal > 0.0) ? (weightedSum / weightTotal) : fallbackBaseline(date, time, dir);
        boolean liveObserved = history.stream().anyMatch(r -> r.date().equals(date));

        // 노선별 수요 가중치 보정 (아산/탕정역이 가장 수요가 많음)
        String activeRoute = Timetable.getActiveRouteName();
        if (activeRoute.contains("아산") || activeRoute.contains("탕정")) {
            demand *= 1.05;
        } else if (activeRoute.contains("천안역")) {
            demand *= 0.94;
        } else if (activeRoute.contains("온양")) {
            demand *= 0.88;
        }

        // 날씨 보정
        Weather wx = weather.at(date, time);
        if (wx == Weather.RAIN || wx == Weather.SNOW) {
            demand *= 1.08;
        }

        // 학사일정 보정
        AcademicCalendar.Period period = AcademicCalendar.periodOf(date);
        int hour = time.getHour();
        boolean isToCampus = (dir == Direction.TO_CAMPUS);

        if (period == AcademicCalendar.Period.VACATION) {
            demand = Math.min(demand * 0.15, 5.0);
        } else if (period == AcademicCalendar.Period.MOVE_OUT_DAY) {
            if (isToCampus) {
                demand *= 0.45;
            } else if (hour == 15 || hour == 17 || hour == 18) {
                demand = Math.max(demand * 1.45, Timetable.CAPACITY * 1.15);
            }
        } else if (period == AcademicCalendar.Period.FINAL_EXAM || period == AcademicCalendar.Period.MIDTERM) {
            demand *= 1.08;
        }

        demand = Math.max(1.0, demand);
        double ratio = demand / Timetable.CAPACITY;
        Level level = Level.of(ratio);

        return Optional.of(new Prediction(time, dir, demand, ratio, level, liveObserved));
    }

    // 이력이 없을 때 사용하는 기본 수요 곡선
    private double fallbackBaseline(LocalDate date, LocalTime time, Direction dir) {
        DayOfWeek dow = date.getDayOfWeek();
        int minOfDay = time.getHour() * 60 + time.getMinute();
        boolean isToCampus = (dir == Direction.TO_CAMPUS);

        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return 8.0 + 7.0 * Math.exp(-Math.pow(minOfDay - 14 * 60, 2) / (2.0 * 180 * 180));
        }
        if (isToCampus) {
            double p08 = 44.0 * Math.exp(-Math.pow(minOfDay - (8 * 60 + 15), 2) / (2.0 * 32 * 32));
            double p10 = 32.0 * Math.exp(-Math.pow(minOfDay - (9 * 60 + 55), 2) / (2.0 * 22 * 22));
            double mid = 18.0 * Math.exp(-Math.pow(minOfDay - (13 * 60 + 10), 2) / (2.0 * 40 * 40));
            return 9.0 + p08 + p10 + mid;
        } else {
            double p1530 = 36.0 * Math.exp(-Math.pow(minOfDay - (15 * 60 + 45), 2) / (2.0 * 18 * 18));
            double p1700 = 39.0 * Math.exp(-Math.pow(minOfDay - (17 * 60), 2) / (2.0 * 26 * 26));
            double p1830 = 38.0 * Math.exp(-Math.pow(minOfDay - (18 * 60 + 30), 2) / (2.0 * 22 * 22));
            return 9.0 + p1530 + p1700 + p1830;
        }
    }

    public Optional<Prediction> betterSlot(LocalDate date, LocalTime currentDep, Direction dir) {
        return Timetable.departures(date).stream()
                .filter(t -> !t.isBefore(currentDep.minusMinutes(30)) && !t.isAfter(currentDep.plusMinutes(40)))
                .filter(t -> !t.equals(currentDep))
                .map(t -> predict(date, t, dir))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .filter(p -> !p.level().atLeast(Level.FULL))
                .min(Comparator.comparingDouble(Prediction::ratio));
    }
}