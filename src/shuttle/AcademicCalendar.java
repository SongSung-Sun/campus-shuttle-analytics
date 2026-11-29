package shuttle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;

// 학사일정(정규학기, 시험기간, 퇴소일, 방학, 휴일) 판별 유틸리티
public final class AcademicCalendar {

    public enum Period {
        SEMESTER("정규학기", 1.00),
        MIDTERM("중간고사", 1.15),
        FINAL_EXAM("기말고사", 1.18),
        MOVE_OUT_DAY("종강·기숙사 퇴소일", 1.35),
        VACATION("방학기간 (축소운행)", 0.12),
        HOLIDAY("주말/휴일", 0.30);

        private final String label;
        private final double factor;

        Period(String label, double factor) {
            this.label = label;
            this.factor = factor;
        }

        public String label() { return label; }
        public double factor() { return factor; }
    }

    private AcademicCalendar() {}

    // 특정 날짜의 학사일정 구분 반환
    public static Period periodOf(LocalDate date) {
        MonthDay md = MonthDay.from(date);

        // 종강 및 기숙사 퇴소일 (12월 14일)
        if (md.equals(MonthDay.of(12, 14))) {
            return Period.MOVE_OUT_DAY;
        }

        // 동계 방학 (12월 15일 ~ 3월 1일)
        if (!md.isBefore(MonthDay.of(12, 15)) || !md.isAfter(MonthDay.of(3, 1))) {
            return Period.VACATION;
        }

        // 하계 방학 (6월 22일 ~ 8월 31일)
        if (!md.isBefore(MonthDay.of(6, 22)) && !md.isAfter(MonthDay.of(8, 31))) {
            return Period.VACATION;
        }

        // 주말 및 지정 공휴일
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY || date.equals(LocalDate.of(2026, 10, 5))) {
            return Period.HOLIDAY;
        }

        // 기말고사 기간
        if ((!md.isBefore(MonthDay.of(12, 8)) && !md.isAfter(MonthDay.of(12, 13))) ||
            (!md.isBefore(MonthDay.of(6, 15)) && !md.isAfter(MonthDay.of(6, 21)))) {
            return Period.FINAL_EXAM;
        }

        // 중간고사 기간
        if ((!md.isBefore(MonthDay.of(10, 20)) && !md.isAfter(MonthDay.of(10, 26))) ||
            (!md.isBefore(MonthDay.of(4, 20)) && !md.isAfter(MonthDay.of(4, 26)))) {
            return Period.MIDTERM;
        }

        return Period.SEMESTER;
    }
}