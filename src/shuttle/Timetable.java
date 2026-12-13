package shuttle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

// 셔틀버스 시간표(평일/주말/방학/외부CSV) 및 노선별 경로·소요시간 관리 클래스
public final class Timetable {

    public static final int CAPACITY = 40;
    public static final String KTX_ROUTE_NAME = "천안아산역(KTX)";

    private static final List<LocalTime> DEFAULT_WEEKDAY_SLOTS;
    private static final List<LocalTime> DEFAULT_WEEKEND_SLOTS;
    private static final List<LocalTime> DEFAULT_VACATION_SLOTS;

    static {
        // 평일 기본 시간표 (08:00 ~ 22:00, 10분 간격)
        List<LocalTime> weekdayList = new ArrayList<>();
        for (LocalTime t = LocalTime.of(8, 0); !t.isAfter(LocalTime.of(22, 0)); t = t.plusMinutes(10)) {
            weekdayList.add(t);
        }
        DEFAULT_WEEKDAY_SLOTS = Collections.unmodifiableList(weekdayList);

        // 주말 기본 시간표 (09:00 ~ 21:00, 30분 간격)
        List<LocalTime> weekendList = new ArrayList<>();
        for (LocalTime t = LocalTime.of(9, 0); !t.isAfter(LocalTime.of(21, 0)); t = t.plusMinutes(30)) {
            weekendList.add(t);
        }
        DEFAULT_WEEKEND_SLOTS = Collections.unmodifiableList(weekendList);

        // 방학 축소 운행 시간표 (09:00 ~ 18:00, 1시간 간격)
        List<LocalTime> vacList = new ArrayList<>();
        for (int h = 9; h <= 18; h++) {
            vacList.add(LocalTime.of(h, 0));
        }
        DEFAULT_VACATION_SLOTS = Collections.unmodifiableList(vacList);
    }

    // 시작 기본 노선을 천안아산역(KTX)으로 설정
    private static volatile List<LocalTime> activeSlots = DEFAULT_WEEKDAY_SLOTS;
    private static volatile boolean customApplied = true;
    private static volatile String activeRouteName = KTX_ROUTE_NAME;

    private Timetable() {}

    // 특정 노선명만 선택 적용 (DB 시간표 또는 외부 CSV 시간표가 있을 경우 slots 함께 반영)
    public static synchronized void applyCustomRoute(String routeName, List<LocalTime> slots) {
        if (routeName != null && !routeName.isBlank()) {
            String trimmed = routeName.trim();
            if (trimmed.startsWith("[CSV] ")) {
                activeRouteName = trimmed;
            } else if (!trimmed.contains("온양") && (trimmed.contains("아산") || trimmed.contains("탕정") || trimmed.contains("KTX"))) {
                activeRouteName = KTX_ROUTE_NAME;
            } else {
                activeRouteName = trimmed;
            }
            customApplied = !"전체 노선 통합".equals(activeRouteName);
        }
        if (slots != null && !slots.isEmpty()) {
            TreeSet<LocalTime> sortedUnique = new TreeSet<>();
            for (LocalTime s : slots) {
                if (!s.isBefore(LocalTime.of(5, 0))) {
                    sortedUnique.add(s);
                }
            }
            if (!sortedUnique.isEmpty()) {
                activeSlots = Collections.unmodifiableList(new ArrayList<>(sortedUnique));
            }
        } else if (activeRouteName != null && activeRouteName.startsWith("[CSV] ")) {
            activeSlots = Collections.emptyList();
        } else {
            activeSlots = DEFAULT_WEEKDAY_SLOTS;
        }
    }

    // 전체 노선 통합 기본 시간표로 복원
    public static synchronized void resetToDefault() {
        activeSlots = DEFAULT_WEEKDAY_SLOTS;
        customApplied = false;
        activeRouteName = "전체 노선 통합";
    }

    public static boolean isCustomApplied() {
        return customApplied;
    }

    public static String getActiveRouteName() {
        return activeRouteName;
    }

    public static int getActiveCapacity() {
        if (activeRouteName != null && activeRouteName.startsWith("[CSV] ")) {
            return CustomRouteCsvRepository.getCapacity(activeRouteName);
        }
        return CAPACITY;
    }

    public static String getRouteWithDirectionLabel(Direction dir) {
        boolean isCorp = activeRouteName != null && activeRouteName.startsWith("[CSV] ")
                && CustomRouteCsvRepository.isCorporateMode(activeRouteName);
        String dirText;
        if (isCorp) {
            dirText = (dir == null || dir == Direction.TO_CAMPUS) ? "출근 (사옥행)" : "퇴근 (역·거점행)";
        } else {
            dirText = (dir == null || dir == Direction.TO_CAMPUS) ? "등교 (캠퍼스행)" : "하교 (역·터미널행)";
        }
        return activeRouteName + " · " + dirText;
    }

    public static String getRoutePathText(String routeName, Direction dir) {
        String name = (routeName == null) ? activeRouteName : routeName;

        if (name != null && name.startsWith("[CSV] ")) {
            return CustomRouteCsvRepository.getPathText(name, dir);
        }

        if (name.contains("온양")) {
            return "아산캠퍼스 > 주은아파트 버스정류장 > 온양온천역 > 아산터미널 > 권곡초 버스정류장 > 아산캠퍼스";
        } else if (name.contains("아산") || name.contains("탕정") || name.contains("KTX")) {
            return "아산캠퍼스 > 탕정역 경유 > 시티프라디움 > 천안아산역/아산역 > 아산캠퍼스";
        } else if (name.contains("천안역")) {
            return "아산캠퍼스 > 월봉동1단지 > 쌍용동하이마트 > 천안역 > 하이렉스파 > 용암마을 > 아산캠퍼스";
        } else if (name.contains("터미널")) {
            return "아산캠퍼스 > 불당상업지구 > 한양병원 > 천안터미널 > 두정동 > 서울대정병원 > 갤러리아 > 아산캠퍼스";
        }
        return "아산캠퍼스 > 주요 역·터미널(천안아산역·천안역·천안터미널·온양온천역) 순환 > 아산캠퍼스";
    }

    // 평일(월~금) 하교 시 해당 노선 및 출발 시각에 학생회관(주요 거점) 정류장에서 탑승 가능한지 판별한다.
    public static boolean isStudentUnionStop(String routeName, DayOfWeek dow, LocalTime depTime) {
        if (routeName == null || dow == null || depTime == null) return false;

        if (routeName.startsWith("[CSV] ")) {
            return CustomRouteCsvRepository.isUnionStop(routeName, dow, depTime.truncatedTo(ChronoUnit.MINUTES));
        }

        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) return false;

        LocalTime t = depTime.truncatedTo(ChronoUnit.MINUTES);

        // 1. 천안아산역(KTX) 하교 학생회관 정차 시간 (평일)
        if (!routeName.contains("온양") && (routeName.contains("아산") || routeName.contains("탕정") || routeName.contains("KTX"))) {
            return Set.of(
                    LocalTime.of(13, 40),
                    LocalTime.of(13, 50),
                    LocalTime.of(14, 40),
                    LocalTime.of(14, 50),
                    LocalTime.of(15, 30),
                    LocalTime.of(19, 45),
                    LocalTime.of(20, 45),
                    LocalTime.of(21, 15)
            ).contains(t);
        }

        // 2. 천안터미널 하교 학생회관 정차 시간 (평일)
        if (!routeName.contains("온양") && routeName.contains("터미널")) {
            return Set.of(
                    LocalTime.of(13, 30),
                    LocalTime.of(13, 50),
                    LocalTime.of(14, 30),
                    LocalTime.of(14, 40),
                    LocalTime.of(14, 50),
                    LocalTime.of(15, 30),
                    LocalTime.of(19, 40),
                    LocalTime.of(20, 40),
                    LocalTime.of(21, 30)
            ).contains(t);
        }

        // 3. 천안역 하교 학생회관 정차 시간 (평일)
        if (routeName.contains("천안역")) {
            return Set.of(
                    LocalTime.of(13, 30),
                    LocalTime.of(13, 40),
                    LocalTime.of(14, 30),
                    LocalTime.of(14, 40),
                    LocalTime.of(15, 30),
                    LocalTime.of(19, 30),
                    LocalTime.of(20, 30),
                    LocalTime.of(21, 20)
            ).contains(t);
        }

        // 4. 온양온천역/아산터미널 하교 학생회관 정차 시간 (평일)
        if (routeName.contains("온양")) {
            return t.equals(LocalTime.of(15, 30));
        }

        return false;
    }

    // 천안아산역(KTX) 평일 시간표의 운행 특이사항 반환
    public static String getKtxSpecialNote(LocalTime depTime) {
        if (depTime == null) return "";
        LocalTime t = depTime.truncatedTo(ChronoUnit.MINUTES);

        if (t.equals(LocalTime.of(8, 45))) return "월~화 2대 운행";
        if (t.equals(LocalTime.of(9, 0))) return "월~목 2대 운행";

        Set<LocalTime> noFriday = Set.of(
                LocalTime.of(8, 35),
                LocalTime.of(8, 40),
                LocalTime.of(8, 50),
                LocalTime.of(9, 5),
                LocalTime.of(9, 15),
                LocalTime.of(10, 20),
                LocalTime.of(10, 30),
                LocalTime.of(10, 55),
                LocalTime.of(11, 25),
                LocalTime.of(12, 15),
                LocalTime.of(12, 35),
                LocalTime.of(13, 50),
                LocalTime.of(14, 50),
                LocalTime.of(15, 35),
                LocalTime.of(15, 50),
                LocalTime.of(16, 30),
                LocalTime.of(16, 50),
                LocalTime.of(17, 30),
                LocalTime.of(17, 50),
                LocalTime.of(18, 15),
                LocalTime.of(18, 45)
        );
        if (noFriday.contains(t)) return "금(X)";
        return "";
    }

    // 시간대별 예측 그래프 전용 표준 시간표 슬롯
    public static List<LocalTime> chartSlots(LocalDate date) {
        if (activeRouteName != null && activeRouteName.startsWith("[CSV] ") && !activeSlots.isEmpty()) {
            return activeSlots;
        }
        if (AcademicCalendar.periodOf(date) == AcademicCalendar.Period.VACATION) {
            return DEFAULT_VACATION_SLOTS;
        }
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return DEFAULT_WEEKEND_SLOTS;
        }
        return DEFAULT_WEEKDAY_SLOTS;
    }

    public static String getDurationAndTrafficText(String routeName, Direction dir) {
        boolean isToCampus = (dir == null || dir == Direction.TO_CAMPUS);
        String name = (routeName == null) ? activeRouteName : routeName;

        if (name != null && name.startsWith("[CSV] ")) {
            int cap = CustomRouteCsvRepository.getCapacity(name);
            String modeDesc = CustomRouteCsvRepository.isCorporateMode(name)
                    ? "기업·상시 통근셔틀 모드 (방학 축소 미적용)"
                    : "대학 캠퍼스 셔틀 모드 (학사일정 반영)";
            return "외부 CSV 커스텀 노선 | 차량 정원: " + cap + "명 | " + modeDesc;
        }

        if (name.contains("온양")) {
            return isToCampus
                    ? "등교 소요시간: 약 20~25분 소요 (온양역 15분 / 아산터미널 20분) | 요금: 1,000원 (교통카드 전용)"
                    : "하교 소요시간: 약 20~25분 소요 (주공아파트·온양온천역·아산터미널 순) | 요금: 1,000원 (교통카드 전용)";
        } else if (name.contains("아산") || name.contains("탕정") || name.contains("KTX")) {
            return "소요시간: 약 15분 내외 | 요금: 무료 (교통카드 태그 불필요)";
        } else if (name.contains("천안역")) {
            return "소요시간: 평시 약 25분 (출·퇴근 교통체증 시 약 30분 소요) | 요금: 1,000원 (교통카드 전용)";
        } else if (name.contains("터미널")) {
            return "소요시간: 평시 약 30분 (교통체증 시 +10분 추가 소요) | 요금: 1,000원 (교통카드 전용)";
        }
        return "노선별 15~30분 소요 (천안아산역 무료 / 유료 노선 1,000원 교통카드 전용)";
    }

    public static boolean runs(LocalDate date) {
        return date != null;
    }

    public static List<LocalTime> departures() {
        return activeSlots;
    }

    public static List<LocalTime> departures(LocalDate date) {
        if (activeRouteName != null && activeRouteName.startsWith("[CSV] ")) {
            return activeSlots;
        }
        if (AcademicCalendar.periodOf(date) == AcademicCalendar.Period.VACATION) {
            return DEFAULT_VACATION_SLOTS;
        }
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return DEFAULT_WEEKEND_SLOTS;
        }
        return activeSlots;
    }
}