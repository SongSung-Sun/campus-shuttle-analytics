package shuttle;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Scanner;

// 천안·아산 실시간 기상청 날씨 콘솔 조회 및 날씨 모델 정의
public class WeatherSystem {

    private static final String[] AREA_KEYWORDS = {"천안", "아산"};
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final List<Region> regions;
    private final KmaWeatherService kma;

    public WeatherSystem(List<Region> regions, KmaWeatherService kma) {
        this.regions = regions;
        this.kma = kma;
    }

    public static void main(String[] args) {
        boolean liveMode = false;
        String filePath = "data/regions.txt";

        for (String arg : args) {
            if ("live".equalsIgnoreCase(arg)) liveMode = true;
            else filePath = arg;
        }

        List<Region> all = new ArrayList<>();
        try {
            all = RegionReader.read(Path.of(filePath));
        } catch (IOException e) {
            System.err.println("지역 파일을 읽지 못해 기본 좌표를 사용합니다: " + e.getMessage());
        }
        List<Region> regions = filterArea(all);
        if (regions.isEmpty()) regions = defaults();

        KmaWeatherService kma = new KmaWeatherService(regions.get(0), new WeatherService.Mock());
        WeatherSystem sys = new WeatherSystem(regions, kma);

        if (liveMode) sys.startLiveBroadcast(10);
        else sys.start();
    }

    private static List<Region> filterArea(List<Region> all) {
        List<Region> out = new ArrayList<>();
        for (Region r : all) {
            for (String k : AREA_KEYWORDS) {
                if (r.getName().contains(k)) {
                    out.add(r);
                    break;
                }
            }
        }
        return out;
    }

    private static List<Region> defaults() {
        List<Region> d = new ArrayList<>();
        d.add(new Region("충청남도 천안시동남구", 63, 110));
        d.add(new Region("충청남도 천안시서북구", 63, 112));
        d.add(new Region("충청남도 아산시", 60, 110));
        return d;
    }

    public void start() {
        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                System.out.print("지역명(천안/아산/동 이름, all, live, quit) : ");
                if (!sc.hasNextLine()) break;
                String input = sc.nextLine().trim();
                if (input.isEmpty()) continue;
                if ("quit".equalsIgnoreCase(input)) break;
                if ("all".equalsIgnoreCase(input)) {
                    printAverage();
                    continue;
                }
                if ("live".equalsIgnoreCase(input)) {
                    startLiveBroadcast(10);
                    break;
                }

                Region target = RegionReader.find(regions, input);
                if (target == null) {
                    List<Region> cands = RegionReader.candidates(regions, input, 5);
                    if (cands.isEmpty()) System.out.println("천안·아산 지역 중에서 찾을 수 없습니다.");
                    else System.out.println("일치하는 지역이 여러 곳입니다: " + cands);
                    continue;
                }
                try {
                    KmaWeatherService.Forecast f = kma.forecast(target, LocalDate.now(), LocalTime.now());
                    System.out.printf("[%s] 날씨: %s | 기온: %.1f℃ | 셔틀 수요계수: x%.2f (예보시각: %s)%n",
                            target.getName(), f.weather.label, f.tempC, f.weather.factor, f.slot);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception e) {
                    System.out.println("기상청 OpenAPI 호출 중 오류: " + e.getMessage());
                }
            }
        }
    }

    // 일정 주기로 천안·아산 기상청 예보 출력
    public void startLiveBroadcast(int intervalSeconds) {
        while (!Thread.currentThread().isInterrupted()) {
            System.out.println("\n[LIVE 기상청 예보] 기준시각: " + LocalDateTime.now().format(TS_FMT));
            printAverage();
            try {
                Thread.sleep(intervalSeconds * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void printAverage() {
        double total = 0;
        int n = 0;
        for (Region r : regions) {
            try {
                KmaWeatherService.Forecast f = kma.forecast(r, LocalDate.now(), LocalTime.now());
                System.out.printf("%-18s | %5.1f℃ | %-4s | 수요계수 x%.2f%n",
                        r.getName(), f.tempC, f.weather.label, f.weather.factor);
                total += f.tempC;
                n++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                System.out.println(r.getName() + " - 오류: " + e.getMessage());
            }
        }
        if (n > 0) System.out.printf("천안·아산 평균 온도 (%d개 지역 기준): %.1f℃%n", n, total / n);
    }
}

// 날씨 상태 및 수요 보정 계수 열거형
enum Weather {
    SUNNY("맑음", 1.00),
    CLOUDY("흐림", 1.03),
    RAIN("비", 1.25),
    SNOW("눈", 1.35);

    public final String label;
    public final double factor;

    Weather(String label, double factor) {
        this.label = label;
        this.factor = factor;
    }

    public static Weather parse(String s) {
        for (Weather w : values()) {
            if (w.label.equals(s) || w.name().equals(s)) return w;
        }
        return SUNNY;
    }

    // 기상청 SKY(하늘상태)와 PTY(강수형태) 코드를 Weather 상수로 변환
    public static Weather fromKma(int sky, int pty) {
        return switch (pty) {
            case 1, 4 -> RAIN;
            case 2, 3 -> SNOW;
            default -> sky >= 3 ? CLOUDY : SUNNY;
        };
    }

    @Override
    public String toString() {
        return label;
    }
}

// 날씨 정보 제공 전략 인터페이스
interface WeatherService {
    Weather at(LocalDate date, LocalTime time);

    default Weather at(Region region, LocalDate date, LocalTime time) {
        return at(date, time);
    }

    // 오프라인 시연용 가상 날씨 구현체
    class Mock implements WeatherService {
        @Override
        public Weather at(LocalDate d, LocalTime t) {
            Random r = new Random((d.toEpochDay() * 8 + t.getHour() / 4) * 0x9E3779B97F4A7C15L);
            double x = r.nextDouble();
            int m = d.getMonthValue();
            if (m == 12 || m <= 2) {
                return x < 0.15 ? Weather.SNOW : x < 0.30 ? Weather.CLOUDY : Weather.SUNNY;
            }
            return x < 0.18 ? Weather.RAIN : x < 0.40 ? Weather.CLOUDY : Weather.SUNNY;
        }
    }
}