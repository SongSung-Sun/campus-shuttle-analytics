package shuttle;

import java.time.LocalDate;
import java.time.LocalTime;

// 셔틀버스 탑승 수요 이력 1건을 저장하는 불변 데이터 객체
public record UsageRecord(
        LocalDate date,
        LocalTime time,
        Direction dir,
        int demand,
        int capacity,
        Weather weather,
        String routeName
) {
    public UsageRecord(LocalDate date, LocalTime time, Direction dir, int demand, int capacity, Weather weather) {
        this(date, time, dir, demand, capacity, weather, "전체 노선 통합");
    }

    // 정원 대비 탑승률 계산
    public double ratio() {
        return capacity <= 0 ? 0.0 : (double) demand / capacity;
    }
}
