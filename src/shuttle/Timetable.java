package shuttle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

// 셔틀버스 시간표(평일/주말/방학) 및 노선별 경로·소요시간 관리 클래스
public final class Timetable {

    public static final int CAPACITY = 40;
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

    // 시작 기본 노선을 수요가 가장 많은 아산/탕정역으로 설정
    private static volatile List<LocalTime> activeSlots = DEFAULT_WEEKDAY_SLOTS;
    private static volatile boolean customApplied = true;
    private static volatile String activeRouteName = "아산/탕정역";

    private Timetable() {}

    // 특정 노선명만 선택 적용 (DB 시간표가 있을 경우 slots 함께 반영)
    public static synchronized void applyCustomRoute(String routeName, List<LocalTime> slots) {
        if (routeName != null && !routeName.isBlank()) {
            activeRouteName = routeName.trim();
            customApplied = !"전체 노선 통합".equals(activeRouteName);
        }
        if (slots != null && !slots.isEmpty()) {
            TreeSet<LocalTime> sortedUnique = new TreeSet<>();
            for (LocalTime s : slots) {
                if (!s.isBefore(LocalTime.of(8, 0))) {
                    sortedUnique.add(s);
                }
            }
            if (!sortedUnique.isEmpty()) {
                activeSlots = Collections.unmodifiableList(new ArrayList<>(sortedUnique));
            }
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

    public static String getRouteWithDirectionLabel(Direction dir) {
        String dirText = (dir == null || dir == Direction.TO_CAMPUS) ? "등교 (캠퍼스행)" : "하교 (역·터미널행)";
        return activeRouteName + " · " + dirText;
    }

    public static String getRoutePathText(String routeName, Direction dir) {
        String name = (routeName == null) ? activeRouteName : routeName;

        // "온양온천역/아산터미널"에 "아산"이 포함되므로 반드시 "온양"을 먼저 검사!
        if (name.contains("온양")) {
            return "아산캠퍼스 > 주은아파트 버스정류장 > 온양온천역 > 아산터미널 > 권곡초 버스정류장 > 아산캠퍼스";
        } else if (name.contains("아산") || name.contains("탕정")) {
            return "아산캠퍼스 > 탕정역 경유 > 시티프라디움 > 천안아산역/아산역 > 아산캠퍼스";
        } else if (name.contains("천안역")) {
            return "아산캠퍼스 > 월봉동1단지 > 쌍용동하이마트 > 천안역 > 하이렉스파 > 용암마을 > 아산캠퍼스";
        } else if (name.contains("터미널")) {
            return "아산캠퍼스 > 불당상업지구 > 한양병원 > 천안터미널 > 두정동 > 서울대정병원 > 갤러리아 > 아산캠퍼스";
        }
        return "아산캠퍼스 > 주요 역·터미널(천안아산역·천안역·천안터미널·온양온천역) 순환 > 아산캠퍼스";
    }

    // 시간대별 예측 그래프 전용 표준 시간표 슬롯 (노선 필터 시에도 그래프 형태 유지)
    public static List<LocalTime> chartSlots(LocalDate date) {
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

        if (name.contains("아산") || name.contains("탕정")) {
            return "소요시간: 약 15분 내외 | 요금: 무료 (교통카드 태그 불필요)";
        } else if (name.contains("천안역")) {
            return "소요시간: 평시 약 25분 (출·퇴근 교통체증 시 약 30분 소요) | 요금: 1,000원 (교통카드 전용)";
        } else if (name.contains("터미널")) {
            return "소요시간: 평시 약 30분 (교통체증 시 +10분 추가 소요) | 요금: 1,000원 (교통카드 전용)";
        } else if (name.contains("온양")) {
            return isToCampus
                    ? "등교 소요시간: 약 20~25분 소요 (온양역 15분 / 아산터미널 20분) | 요금: 1,000원 (교통카드 전용)"
                    : "하교 소요시간: 약 20~25분 소요 (주공아파트·온양온천역·아산터미널 순) | 요금: 1,000원 (교통카드 전용)";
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