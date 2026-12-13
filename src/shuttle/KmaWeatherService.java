package shuttle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

//기상청 단기예보 OpenAPI를 호출해 기온과 날씨 상태를 조회하는 서비스
public class KmaWeatherService implements WeatherService {
 public static final String DEFAULT_SERVICE_KEY =
         "0faaf515241eb197e33a38bb70ddb909f0bf478550e440dd6b05e33bdc871648";
 private static final String API_URL =
         "https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0/getVilageFcst";
 private static final int[] BASE_HOURS = {2, 5, 8, 11, 14, 17, 20, 23};
 private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;


    // 예보 조회 결과 데이터 클래스
    public static final class Forecast {
        public final Weather weather;
        public final double tempC;
        public final String slot;

        public Forecast(Weather weather, double tempC, String slot) {
            this.weather = weather;
            this.tempC = tempC;
            this.slot = slot;
        }
    }

    private final String serviceKey;
    private final Region defaultRegion;
    private final WeatherService fallback;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    // 격자 좌표별 발표 시각 단기예보 캐시
    private final Map<String, TreeMap<String, Map<String, String>>> cache = new HashMap<>();
    private String cachedBase = "";

    public KmaWeatherService(Region defaultRegion, WeatherService fallback) {
        this(resolveKey(), defaultRegion, fallback);
    }

    public KmaWeatherService(String serviceKey, Region defaultRegion, WeatherService fallback) {
        this.serviceKey = (serviceKey == null || serviceKey.isBlank()) ? DEFAULT_SERVICE_KEY : serviceKey.trim();
        this.defaultRegion = defaultRegion;
        this.fallback = fallback;
    }

    public static String resolveKey() {
        String env = System.getenv("KMA_SERVICE_KEY");
        return (env != null && !env.isBlank()) ? env.trim() : DEFAULT_SERVICE_KEY;
    }

    @Override
    public Weather at(LocalDate d, LocalTime t) {
        return at(defaultRegion, d, t);
    }

    @Override
    public Weather at(Region region, LocalDate d, LocalTime t) {
        LocalDate today = LocalDate.now();
        if (d.isBefore(today) || d.isAfter(today.plusDays(2))) {
            return fallback.at(d, t);
        }
        try {
            return forecast(region, d, t).weather;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("조회 실패, 대체 날씨 사용: " + e.getMessage());
        }
        return fallback.at(d, t);
    }

    // 지정 지역·날짜·시각의 기상청 단기예보 조회
    public Forecast forecast(Region region, LocalDate date, LocalTime time)
            throws IOException, InterruptedException {
        LocalDateTime base = baseOf(LocalDateTime.now());
        String baseDate = base.format(YMD);
        String baseTime = String.format("%02d00", base.getHour());

        if (!cachedBase.equals(baseDate + baseTime)) {
            cache.clear();
            cachedBase = baseDate + baseTime;
        }
        String key = region.getNx() + "_" + region.getNy();
        TreeMap<String, Map<String, String>> slots = cache.get(key);
        if (slots == null) {
            slots = load(region, baseDate, baseTime);
            cache.put(key, slots);
        }

        String want = date.format(YMD) + String.format("%02d00", time.getHour());
        String found = slots.ceilingKey(want);
        if (found == null) found = slots.floorKey(want);
        if (found == null) throw new IOException("예보 범위를 벗어났습니다: " + want);

        Map<String, String> v = slots.get(found);
        double tmp = Double.parseDouble(v.getOrDefault("TMP", "15"));
        int sky = Integer.parseInt(v.getOrDefault("SKY", "1"));
        int pty = Integer.parseInt(v.getOrDefault("PTY", "0"));
        return new Forecast(Weather.fromKma(sky, pty), tmp, found);
    }

    // 현재 시각 기준 가장 최근 기상청 발표 시각 계산
    static LocalDateTime baseOf(LocalDateTime now) {
        LocalDateTime t = now.minusMinutes(15);
        for (int i = BASE_HOURS.length - 1; i >= 0; i--) {
            if (t.getHour() >= BASE_HOURS[i]) {
                return t.toLocalDate().atTime(BASE_HOURS[i], 0);
            }
        }
        return t.toLocalDate().minusDays(1).atTime(23, 0);
    }

    private TreeMap<String, Map<String, String>> load(Region r, String baseDate, String baseTime)
            throws IOException, InterruptedException {
        String encodedKey = serviceKey.contains("%")
                ? serviceKey
                : URLEncoder.encode(serviceKey, StandardCharsets.UTF_8);

        String url = API_URL
                + "?serviceKey=" + encodedKey
                + "&pageNo=1&numOfRows=350&dataType=JSON"
                + "&base_date=" + baseDate + "&base_time=" + baseTime
                + "&nx=" + r.getNx() + "&ny=" + r.getNy();

        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());

        JsonObject response;
        try {
            response = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonObject("response");
        } catch (RuntimeException e) {
            throw new IOException("JSON 파싱 오류");
        }
        if (response == null) throw new IOException("응답에 response 객체가 없습니다.");

        JsonObject header = response.getAsJsonObject("header");
        if (!"00".equals(header.get("resultCode").getAsString())) {
            throw new IOException("기상청 오류: " + header.get("resultMsg").getAsString());
        }

        JsonObject body = response.getAsJsonObject("body");
        if (body == null || !body.has("items") || !body.get("items").isJsonObject()) {
            throw new IOException("기상청 예보 items 데이터가 비어 있습니다.");
        }

        JsonArray items = body.getAsJsonObject("items").getAsJsonArray("item");
        TreeMap<String, Map<String, String>> slots = new TreeMap<>();
        for (JsonElement e : items) {
            JsonObject o = e.getAsJsonObject();
            String slot = o.get("fcstDate").getAsString() + o.get("fcstTime").getAsString();
            slots.computeIfAbsent(slot, k -> new HashMap<>())
                    .put(o.get("category").getAsString(), o.get("fcstValue").getAsString());
        }
        return slots;
    }
}