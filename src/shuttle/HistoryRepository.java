package shuttle;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

// 과거 탑승 이력 CSV 파일 저장 및 시뮬레이션 데이터 생성 저장소
public class HistoryRepository {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final LocalTime START_TIME = LocalTime.of(8, 0);

    // 수요가 많은 순서대로 노선 배열 정의 (1순위: 아산/탕정역)
    public static final String[] ROUTE_NAMES = {
            "아산/탕정역",
            "천안터미널",
            "천안역",
            "온양온천역"
    };

    private final Path csvPath;
    private final WeatherService weather;
    private final List<UsageRecord> records = new ArrayList<>();

    public HistoryRepository(Path csvPath, WeatherService weather) {
        this.csvPath = csvPath;
        this.weather = weather;
    }

    public Path file() {
        return csvPath;
    }

    public synchronized List<UsageRecord> all() {
        return Collections.unmodifiableList(new ArrayList<>(records));
    }

    // 방향과 출발 시각(및 현재 적용된 노선 필터)에 해당하는 이력 조회
    public synchronized List<UsageRecord> find(Direction dir, LocalTime time) {
        String activeRoute = Timetable.getActiveRouteName();
        boolean filterByRoute = Timetable.isCustomApplied() && !"전체 노선 통합".equals(activeRoute);

        List<UsageRecord> matched = records.stream()
                .filter(r -> r.dir() == dir && r.time().equals(time))
                .filter(r -> !filterByRoute || matchesRoute(r.routeName(), activeRoute))
                .collect(Collectors.toList());

        if (!matched.isEmpty()) return matched;
        return records.stream()
                .filter(r -> r.dir() == dir && r.time().equals(time))
                .collect(Collectors.toList());
    }

    public static boolean matchesRoute(String recordRoute, String filterRoute) {
        if (filterRoute == null || filterRoute.contains("전체")) return true;
        if (recordRoute == null) return false;
        if (filterRoute.contains("아산") || filterRoute.contains("탕정")) {
            return recordRoute.contains("아산") || recordRoute.contains("탕정");
        }
        if (filterRoute.contains("천안역")) return recordRoute.contains("천안역");
        if (filterRoute.contains("터미널")) return recordRoute.contains("터미널");
        if (filterRoute.contains("온양")) return recordRoute.contains("온양");
        return recordRoute.equals(filterRoute);
    }

    public synchronized void add(UsageRecord record) {
        if (record != null) {
            records.add(record);
        }
    }

    public synchronized void loadOrGenerate() {
        records.clear();
        if (Files.exists(csvPath)) {
            try (BufferedReader br = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8)) {
                String line;
                boolean header = true;
                while ((line = br.readLine()) != null) {
                    if (header) { header = false; continue; }
                    if (line.isBlank()) continue;
                    String[] p = line.split(",");
                    if (p.length < 6) continue;

                    LocalDate d = LocalDate.parse(p[0].trim());
                    LocalTime t = LocalTime.parse(p[1].trim());
                    if (t.isBefore(START_TIME)) continue;

                    Direction dir = Direction.valueOf(p[2].trim());
                    int demand = Integer.parseInt(p[3].trim());
                    int cap = Integer.parseInt(p[4].trim());
                    Weather wx = Weather.valueOf(p[5].trim());
                    String route = (p.length >= 7 && !p[6].isBlank()) ? p[6].trim() : "아산/탕정역";
                    records.add(new UsageRecord(d, t, dir, demand, cap, wx, route));
                }
            } catch (Exception e) {
                records.clear();
            }
        }
        if (records.isEmpty()) {
            regenerate();
        }
    }

    // 최근 21일간의 요일별·노선별 탑승 이력 데이터 재생성
    public synchronized void regenerate() {
        records.clear();
        RouteTimetableRepository routeRepo = new RouteTimetableRepository();
        List<LocalTime> monThuSlots = routeRepo.findAllDistinctDepartureTimesFrom08("WEEKDAY", false);
        List<LocalTime> friSlots = routeRepo.findAllDistinctDepartureTimesFrom08("WEEKDAY", true);

        if (monThuSlots.isEmpty()) monThuSlots = Timetable.departures();
        if (friSlots.isEmpty()) friSlots = monThuSlots;

        Random rnd = new Random(2026L);
        LocalDate end = LocalDate.now().minusDays(1);
        LocalDate start = end.minusDays(20);

        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            DayOfWeek dow = d.getDayOfWeek();
            List<LocalTime> daySlots;
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
                daySlots = Timetable.departures(d);
            } else if (dow == DayOfWeek.FRIDAY) {
                daySlots = friSlots;
            } else {
                daySlots = monThuSlots;
            }

            for (String routeName : ROUTE_NAMES) {
                for (LocalTime slot : daySlots) {
                    if (slot.isBefore(START_TIME)) continue;
                    for (Direction dir : Direction.values()) {
                        Weather wx = weather.at(d, slot);
                        int demand = simulateRoutePatternDemand(routeName, slot, dir, dow, wx, rnd);
                        records.add(new UsageRecord(d, slot, dir, demand, Timetable.CAPACITY, wx, routeName));
                    }
                }
            }
        }
        save();
    }

    private static double gaussian(int minuteOfDay, int centerMin, double sigmaMin) {
        double diff = minuteOfDay - centerMin;
        return Math.exp(-(diff * diff) / (2.0 * sigmaMin * sigmaMin));
    }

    // 노선별·시간대별 수요
    private int simulateRoutePatternDemand(String routeName, LocalTime slot, Direction dir, DayOfWeek dow, Weather wx, Random rnd) {
        int minOfDay = slot.getHour() * 60 + slot.getMinute();
        boolean isToCampus = (dir == Direction.TO_CAMPUS);
        boolean isWeekend = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY);

        double routeWeight = switch (routeName) {
            case "아산/탕정역" -> 1.15;
            case "천안터미널"  -> 1.06;
            case "천안역"      -> 0.96;
            default            -> 0.90;
        };

        if (isWeekend) {
            double wkBase = 8.0 + 7.0 * gaussian(minOfDay, 14 * 60, 180.0);
            if (dow == DayOfWeek.SUNDAY && isToCampus) {
                wkBase += 6.0 * gaussian(minOfDay, 18 * 60 + 30, 90.0);
            }
            wkBase *= routeWeight;
            if (wx == Weather.RAIN || wx == Weather.SNOW) wkBase *= 1.10;
            return Math.max(4, Math.min(22, (int) Math.round(wkBase) + (rnd.nextInt(5) - 2)));
        }

        double dowWeight = switch (dow) {
            case MONDAY    -> 1.08;
            case TUESDAY   -> 1.04;
            case WEDNESDAY -> 1.03;
            case THURSDAY  -> 0.96;
            case FRIDAY    -> 0.90;
            default        -> 1.00;
        };

        double demand;
        if (isToCampus) {	// 등교: 08:00 첫차부터 수요가 많도록 08:15 중심 피크 설정
            double peak08 = 44.0 * gaussian(minOfDay, 8 * 60 + 15, 32.0);
            double peak10 = 32.0 * gaussian(minOfDay, 9 * 60 + 55, 22.0);
            double midWave = 18.0 * gaussian(minOfDay, 13 * 60 + 10, 40.0);
            double eveWave = 12.0 * gaussian(minOfDay, 18 * 60, 40.0);

            double base = 9.0 + peak08 + peak10 + midWave + eveWave;
            if (dow == DayOfWeek.FRIDAY && minOfDay < 12 * 60) {
                base *= 0.82;
            }
            demand = base * routeWeight * dowWeight;
        } else {	// 하교: 15:30~16:00 피크 + 17:00 전후 피크 + 18:10~18:50(6시 20분 수업 종료 직후) 피크
            double peak1530 = 36.0 * gaussian(minOfDay, 15 * 60 + 45, 18.0);
            double peak1700 = 39.0 * gaussian(minOfDay, 17 * 60, 26.0);
            double peak1830 = 38.0 * gaussian(minOfDay, 18 * 60 + 30, 22.0);

            if (dow == DayOfWeek.FRIDAY) {
                double friEarly = 38.0 * gaussian(minOfDay, 14 * 60 + 30, 35.0);
                demand = (9.0 + friEarly + peak1530 * 0.85 + peak1830 * 0.75) * routeWeight;
            } else {
                demand = (9.0 + peak1530 + peak1700 + peak1830) * routeWeight * dowWeight;
            }
        }

        if (wx == Weather.RAIN || wx == Weather.SNOW) {
            demand *= 1.10;
        }

        int noise = rnd.nextInt(5) - 2;
        int result = (int) Math.round(demand) + noise;
        return Math.max(4, Math.min(62, result));
    }

    public synchronized void save() {
        try {
            if (csvPath.getParent() != null) {
                Files.createDirectories(csvPath.getParent());
            }
            try (BufferedWriter bw = Files.newBufferedWriter(csvPath, StandardCharsets.UTF_8)) {
                bw.write("date,time,dir,demand,capacity,weather,route");
                bw.newLine();
                for (UsageRecord r : records) {
                    bw.write(String.format("%s,%s,%s,%d,%d,%s,%s",
                            r.date(), r.time().format(HM), r.dir().name(),
                            r.demand(), r.capacity(), r.weather().name(),
                            r.routeName() != null ? r.routeName() : "아산/탕정역"));
                    bw.newLine();
                }
            }
        } catch (IOException e) {
            System.err.println("[이력 저장 오류] " + e.getMessage());
        }
    }
}