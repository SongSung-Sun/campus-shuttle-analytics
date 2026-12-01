package shuttle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 천안역·아산역(1호선 일반/급행·무궁화호), 천안아산역(KTX) 연계 시간표 조회 서비스
public class TrainScheduleService {

    public static final String TAGO_SERVICE_KEY =
            "0faaf515241eb197e33a38bb70ddb909f0bf478550e440dd6b05e33bdc871648";

    public record TrainDeparture(
            String stationName,   // 천안역, 아산역, 천안아산역
            String trainType,     // 1호선, 1호선(급행), 무궁화호, KTX
            String direction,     // 상행 / 하행
            String destination,   // 행선지 (청량리, 용산, 광운대, 신창, 서울, 부산 등)
            LocalTime depTime,    // 출발 시각
            String note           // 급행, 경부선, 장항선 등
    ) {}

    public List<TrainDeparture> getUpcomingTrains(String stationName, LocalDate date, LocalTime currentTime) {
        List<TrainDeparture> result = new ArrayList<>();

        // 1) TAGO OpenAPI 조회 시도
        try {
            if ("천안역".equals(stationName) || "아산역".equals(stationName)) {
                result.addAll(fetchSubwayFromTago(stationName, date, currentTime));
                result.addAll(fetchTrainFromTago(stationName, "02", date, currentTime)); // 02: 무궁화호
            } else if ("천안아산역".equals(stationName)) {
                result.addAll(fetchTrainFromTago(stationName, "00", date, currentTime)); // 00: KTX
            }
        } catch (Exception ignored) {
            // API 미응답·오프라인 시 DB 폴백으로 전환
        }

        // 2) API 결과가 비어 있으면 MySQL train_timetable 테이블 조회
        if (result.isEmpty()) {
            result = fetchFromDatabase(stationName, date, currentTime);
        }

        result.sort((a, b) -> a.depTime().compareTo(b.depTime()));
        return result;
    }

    private List<TrainDeparture> fetchSubwayFromTago(String stationName, LocalDate date, LocalTime now) throws Exception {
        String subwayStationId = "천안역".equals(stationName) ? "MTRKR1P169" : "MTRKR1P172";
        DayOfWeek dow = date.getDayOfWeek();
        String dailyType = (dow == DayOfWeek.SATURDAY) ? "02" : (dow == DayOfWeek.SUNDAY ? "03" : "01");

        List<TrainDeparture> list = new ArrayList<>();
        for (String upDown : new String[]{"U", "D"}) {
            String apiUrl = "http://apis.data.go.kr/1613000/SubwayInfoService/getSubwaySttnAcctoSchdulList"
                    + "?serviceKey=" + URLEncoder.encode(TAGO_SERVICE_KEY, StandardCharsets.UTF_8)
                    + "&pageNo=1&numOfRows=50&_type=xml"
                    + "&subwayStationId=" + subwayStationId
                    + "&dailyTypeCode=" + dailyType
                    + "&upDownTypeCode=" + upDown;

            String xml = httpGet(apiUrl);
            Matcher itemMatcher = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL).matcher(xml);
            while (itemMatcher.find()) {
                String item = itemMatcher.group(1);
                String depStr = extractTag(item, "depTime");
                String endSubway = extractTag(item, "endSubwayStationNm");
                if (depStr.length() >= 4) {
                    LocalTime dep = LocalTime.of(
                            Integer.parseInt(depStr.substring(0, 2)) % 24,
                            Integer.parseInt(depStr.substring(2, 4))
                    );
                    if (!dep.isBefore(now)) {
                        boolean isExpress = endSubway.contains("청량리") || endSubway.contains("용산");
                        String type = isExpress ? "1호선(급행)" : "1호선";
                        String dir = "U".equals(upDown) ? "상행" : "하행";
                        list.add(new TrainDeparture(stationName, type, dir, endSubway, dep, isExpress ? "급행" : "일반"));
                    }
                }
            }
        }
        return list;
    }

    private List<TrainDeparture> fetchTrainFromTago(String stationName, String gradeCode, LocalDate date, LocalTime now) throws Exception {
        String depPlaceId = switch (stationName) {
            case "천안역" -> "NAT010971";
            case "아산역" -> "NAT080147";
            case "천안아산역" -> "NAT010973";
            default -> "";
        };
        String arrPlaceId = "00".equals(gradeCode) ? "NAT010000" : "NAT010032";
        String ymd = date.format(DateTimeFormatter.BASIC_ISO_DATE);

        String apiUrl = "http://apis.data.go.kr/1613000/TrainInfoService/getStrtpntAlocFndTrainInfo"
                + "?serviceKey=" + URLEncoder.encode(TAGO_SERVICE_KEY, StandardCharsets.UTF_8)
                + "&pageNo=1&numOfRows=30&_type=xml"
                + "&depPlaceId=" + depPlaceId
                + "&arrPlaceId=" + arrPlaceId
                + "&depPlandTime=" + ymd
                + "&trainGradeCode=" + gradeCode;

        String xml = httpGet(apiUrl);
        List<TrainDeparture> list = new ArrayList<>();
        Matcher itemMatcher = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL).matcher(xml);
        while (itemMatcher.find()) {
            String item = itemMatcher.group(1);
            String depPlandTime = extractTag(item, "depplandtime");
            String arrPlaceName = extractTag(item, "arrplacename");
            String trainGradeName = extractTag(item, "traingradename");
            if (depPlandTime.length() >= 12) {
                LocalTime dep = LocalTime.of(
                        Integer.parseInt(depPlandTime.substring(8, 10)),
                        Integer.parseInt(depPlandTime.substring(10, 12))
                );
                if (!dep.isBefore(now)) {
                    String type = trainGradeName.isEmpty() ? ("00".equals(gradeCode) ? "KTX" : "무궁화호") : trainGradeName;
                    list.add(new TrainDeparture(stationName, type, "상행", arrPlaceName, dep, "코레일"));
                }
            }
        }
        return list;
    }

    private List<TrainDeparture> fetchFromDatabase(String stationName, LocalDate date, LocalTime now) {
        List<TrainDeparture> list = new ArrayList<>();
        DayOfWeek dow = date.getDayOfWeek();
        String dayType = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) ? "WEEKEND" : "WEEKDAY";

        String sql = "SELECT station_name, train_type, direction, destination, dep_time, note " +
                     "FROM train_timetable WHERE station_name = ? AND day_type = ? AND dep_time >= ? " +
                     "ORDER BY dep_time ASC LIMIT 15";

        try (Connection conn = DBConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, stationName);
            ps.setString(2, dayType);
            ps.setTime(3, Time.valueOf(now));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TrainDeparture(
                            rs.getString("station_name"),
                            rs.getString("train_type"),
                            rs.getString("direction"),
                            rs.getString("destination"),
                            rs.getTime("dep_time").toLocalTime(),
                            rs.getString("note")
                    ));
                }
            }
        } catch (SQLException e) {
            System.err.println("[DB 오류] 열차 시간표 조회 실패: " + e.getMessage());
        }
        return list;
    }

    private String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(2500);
        conn.setReadTimeout(2500);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    private String extractTag(String xml, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">(.*?)</" + tag + ">").matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }
}