package shuttle;

import java.time.Duration;
import java.time.LocalDateTime;

// 실시간 및 배속 시연을 지원하는 시뮬레이션 시계 클래스
public class SimulationClock {
    private LocalDateTime baseSimTime = LocalDateTime.now();
    private LocalDateTime baseRealTime = LocalDateTime.now();
    private int speed = 1;

    // 현재 시연 시각 계산 반환
    public synchronized LocalDateTime now() {
        if (speed == 0) {
            return baseSimTime;
        }
        long elapsedMillis = Duration.between(baseRealTime, LocalDateTime.now()).toMillis();
        return baseSimTime.plus(Duration.ofMillis(elapsedMillis * speed));
    }

    // 특정 날짜/시각으로 시연 기준 시각 설정
    public synchronized void setSimulatedTime(LocalDateTime target) {
        this.baseSimTime = target;
        this.baseRealTime = LocalDateTime.now();
    }

    // 실제 현재 시각으로 복원
    public synchronized void resetToRealTime() {
        this.baseSimTime = LocalDateTime.now();
        this.baseRealTime = LocalDateTime.now();
        this.speed = 1;
    }

    // 배속 변경 (0: 일시정지, 1: 실시간, 10: 10배속, 60: 60배속)
    public synchronized void setSpeed(int speed) {
        this.baseSimTime = now();
        this.baseRealTime = LocalDateTime.now();
        this.speed = Math.max(0, speed);
    }
}