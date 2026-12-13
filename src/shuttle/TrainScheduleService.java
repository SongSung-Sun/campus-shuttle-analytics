package shuttle;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// 역별(아산역 · 천안아산역 · 천안역 · 온양온천역) 실시간 전철 · 열차 도착 및 지연 정보 제공 서비스
public class TrainScheduleService {

    // 1) 서울 열린데이터광장 - 지하철 실시간 도착/위치 전용 인증키
    private static final String SEOUL_SUBWAY_API_KEY = "50616c6a4f67796737366d74737746";
    private static final String SEOUL_SUBWAY_BACKUP_KEY = "464f667a5a6779673130334a64564d6b";

    // 2) 공공데이터포털 - 국토교통부(TAGO) 열차정보 일반인증키
    private static final String KORAIL_TAGO_API_KEY = "0faaf515241eb197e33a38bb70ddb909f0bf478550e440dd6b05e33bdc871648";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    // API 과호출 방지를 위한 20초 메모리 캐시
    private static volatile String lastCacheKey = "";
    private static volatile long lastCacheEpochMs = 0L;
    private static volatile List<TrainDeparture> lastCachedList = List.of();

    public record TrainDeparture(
            String trainType,
            String trainNo,
            String destination,
            String direction, // "상행" 또는 "하행"
            LocalTime depTime,
            int delayMinutes,
            String statusMsg,
            boolean isLiveApi
    ) {
        public boolean isDelayed() {
            return delayMinutes > 0;
        }
    }

    private String resolveSeoulApiKey() {
        String env = System.getenv("SEOUL_SUBWAY_API_KEY");
        if (env != null && !env.isBlank()) return env.trim();
        return SEOUL_SUBWAY_API_KEY.trim();
    }

    private String resolveKorailApiKey() {
        String env = System.getenv("KORAIL_TAGO_API_KEY");
        if (env != null && !env.isBlank()) return env.trim();
        return KORAIL_TAGO_API_KEY.trim();
    }

    // 기존 3개 인자 호출부(RealtimePanel 등) 호환용 오버로딩
    public List<TrainDeparture> getUpcomingTrains(String station, LocalDate date, LocalTime nowTime) {
        return getUpcomingTrains(station, date, nowTime, "ALL");
    }

    /*
     선택한 역 및 방향 필터("ALL", "DOWN", "UP")에 맞는 열차 목록 반환
     - 등교(TO_CAMPUS) 연계: "DOWN" (서울·수도권 -> 천안·아산 방면 하행)
     - 하교(FROM_CAMPUS) 연계: "UP" (천안·아산 -> 서울·수도권 방면 상행)
    */
    public List<TrainDeparture> getUpcomingTrains(String station, LocalDate date, LocalTime nowTime, String dirFilter) {
        if (station == null) station = "아산역";
        LocalTime base = (nowTime != null) ? nowTime.truncatedTo(ChronoUnit.MINUTES) : LocalTime.now().truncatedTo(ChronoUnit.MINUTES);
        LocalDate targetDate = (date != null) ? date : LocalDate.now();
        boolean isWeekend = targetDate.getDayOfWeek() == DayOfWeek.SATURDAY
                || targetDate.getDayOfWeek() == DayOfWeek.SUNDAY;

        List<TrainDeparture> regularTimetable = buildRegularTimetableList(station, isWeekend);
        List<TrainDeparture> allTrains = null;

        boolean isLiveNow = targetDate.equals(LocalDate.now())
                && Math.abs(Duration.between(LocalTime.now(), base).toMinutes()) <= 15;

        if (isLiveNow) {
            String cacheKey = station + "_" + targetDate;
            long nowMs = System.currentTimeMillis();
            if (cacheKey.equals(lastCacheKey) && (nowMs - lastCacheEpochMs) < 20_000L && !lastCachedList.isEmpty()) {
                allTrains = lastCachedList;
            } else {
                List<TrainDeparture> liveResult = new ArrayList<>();

                // 1) 서울 열린데이터광장 1호선 실시간 도착 + 열차 위치(realtimePosition) 교차 검증
                if (!station.contains("천안아산") && !resolveSeoulApiKey().isEmpty()) {
                    Map<String, String> livePositions = fetchSeoulLine1Positions(resolveSeoulApiKey());
                    List<TrainDeparture> subwayList = fetchSeoulSubwayRealtimeArrival(
                            station, base, resolveSeoulApiKey(), livePositions, regularTimetable
                    );
                    if (subwayList.isEmpty() && !SEOUL_SUBWAY_BACKUP_KEY.isBlank()) {
                        subwayList = fetchSeoulSubwayRealtimeArrival(
                                station, base, SEOUL_SUBWAY_BACKUP_KEY, livePositions, regularTimetable
                        );
                    }
                    liveResult.addAll(subwayList);
                }

                // 2) 공공데이터포털 TAGO KTX·일반열차 실시간 API
                if (!resolveKorailApiKey().isEmpty()) {
                    liveResult.addAll(fetchKorailTagoRealtimeTrains(station, targetDate, base));
                }

                if (!liveResult.isEmpty()) {
                    LocalTime lastLiveTime = liveResult.stream()
                            .map(TrainDeparture::depTime)
                            .max(LocalTime::compareTo)
                            .orElse(base.plusMinutes(15));

                    for (TrainDeparture sched : regularTimetable) {
                        if (sched.depTime().isAfter(lastLiveTime.plusMinutes(4))) {
                            liveResult.add(sched);
                        }
                    }

                    lastCacheKey = cacheKey;
                    lastCacheEpochMs = nowMs;
                    lastCachedList = liveResult;
                    allTrains = liveResult;
                }
            }
        }

        if (allTrains == null) {
            allTrains = regularTimetable;
        }

        return filterAndSort(allTrains, base, dirFilter);
    }

    private List<TrainDeparture> filterAndSort(List<TrainDeparture> list, LocalTime base, String dirFilter) {
        return list.stream()
                .filter(t -> !t.depTime().isBefore(base))
                .filter(t -> {
                    if ("DOWN".equals(dirFilter)) return "하행".equals(t.direction());
                    if ("UP".equals(dirFilter)) return "상행".equals(t.direction());
                    return true;
                })
                .sorted(Comparator.comparing(TrainDeparture::depTime))
                .limit(18)
                .collect(Collectors.toList());
    }
    
    // 서울 열린데이터광장 1호선 실시간 열차 위치정보 (realtimePosition) 조회
    private Map<String, String> fetchSeoulLine1Positions(String apiKey) {
        Map<String, String> posMap = new HashMap<>();
        try {
            String encodedLine = URLEncoder.encode("1호선", StandardCharsets.UTF_8);
            String url = "http://swopenAPI.seoul.go.kr/api/subway/"
                    + apiKey
                    + "/json/realtimePosition/0/100/"
                    + encodedLine;

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() != 200) return posMap;

            String body = res.body();
            String[] items = body.split("\\{\"beginRow\"");
            for (int i = 1; i < items.length; i++) {
                String block = items[i];
                String trainNo = extractJsonString(block, "trainNo");
                String statnNm = extractJsonString(block, "statnNm");
                String trainSttus = extractJsonString(block, "trainSttus");
                if (trainNo != null && statnNm != null) {
                    String stLabel = "0".equals(trainSttus) ? "진입"
                            : "1".equals(trainSttus) ? "도착"
                            : "2".equals(trainSttus) ? "출발" : "운행중";
                    posMap.put(trainNo, statnNm + " " + stLabel);
                }
            }
        } catch (Exception ignored) {
        }
        return posMap;
    }

    // 서울 열린데이터광장 실시간 지하철 도착정보 OpenAPI + 실제 지연 계산
    private List<TrainDeparture> fetchSeoulSubwayRealtimeArrival(
            String stationName,
            LocalTime base,
            String apiKey,
            Map<String, String> livePositions,
            List<TrainDeparture> regularTimetable
    ) {
        List<TrainDeparture> out = new ArrayList<>();
        try {
            String cleanStation = stationName.replace("역", "").trim();
            String encodedStation = URLEncoder.encode(cleanStation, StandardCharsets.UTF_8);
            String url = "http://swopenAPI.seoul.go.kr/api/subway/"
                    + apiKey
                    + "/json/realtimeStationArrival/0/20/"
                    + encodedStation;

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() != 200) return out;

            String body = res.body();
            String[] items = body.split("\\{\"beginRow\"");
            for (int i = 1; i < items.length; i++) {
                String block = items[i];
                String subwayId = extractJsonString(block, "subwayId");
                if (!"1001".equals(subwayId)) continue;

                String btrainNo = extractJsonString(block, "btrainNo");
                String updnLine = extractJsonString(block, "updnLine");
                String bstatnNm = extractJsonString(block, "bstatnNm");
                String btrainSttus = extractJsonString(block, "btrainSttus");
                String barvlDtStr = extractJsonString(block, "barvlDt");
                String arvlMsg2 = extractJsonString(block, "arvlMsg2");
                String arvlMsg3 = extractJsonString(block, "arvlMsg3");
                String arvlCd = extractJsonString(block, "arvlCd");

                int sec = 0;
                try {
                    sec = Integer.parseInt(barvlDtStr);
                } catch (NumberFormatException ignored) {}

                int estimatedMinutes = (sec > 0)
                        ? Math.max(1, (int) Math.round(sec / 60.0))
                        : estimateMinutesFromArrivalMsg(arvlMsg2, arvlCd, i);

                LocalTime estDep = base.plusMinutes(estimatedMinutes);
                String type = "급행".equals(btrainSttus) ? "1호선(급행)" : "1호선";
                String dir = (updnLine != null && updnLine.contains("하행")) ? "하행" : "상행";
                String dest = (bstatnNm != null && !bstatnNm.isBlank()) ? bstatnNm : (dir.equals("상행") ? "광운대" : "신창");

                int delayMin = 0;
                if (arvlMsg2 != null && arvlMsg2.contains("지연")) {
                    delayMin = extractDelayMinutesFromText(arvlMsg2, 4);
                } else {
                    delayMin = estimateScheduleDelay(estDep, dir, regularTimetable);
                }

                String posInfo = (btrainNo != null && livePositions.containsKey(btrainNo))
                        ? livePositions.get(btrainNo)
                        : (arvlMsg3 != null && !arvlMsg3.isBlank() ? arvlMsg3 : (arvlMsg2 != null ? arvlMsg2 : "운행중"));

                String trainTag = (btrainNo != null && !btrainNo.isBlank()) ? "[열차 K" + btrainNo + "] " : "";
                String status = "[실시간 OpenAPI] " + trainTag + (arvlMsg2 != null ? arvlMsg2 : "운행 중")
                        + " · 현위치: " + posInfo
                        + (delayMin > 0 ? " (정시 대비 +" + delayMin + "분 지연 감지)" : " (정시 운행)");

                out.add(new TrainDeparture(type, btrainNo != null ? btrainNo : "", dest, dir, estDep, delayMin, status, true));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private int estimateScheduleDelay(LocalTime estDep, String direction, List<TrainDeparture> regularTimetable) {
        LocalTime closestPrior = null;
        for (TrainDeparture sched : regularTimetable) {
            if (!direction.equals(sched.direction())) continue;
            if (!sched.depTime().isAfter(estDep)) {
                closestPrior = sched.depTime();
            } else {
                break;
            }
        }
        if (closestPrior == null) return 0;
        long diff = Duration.between(closestPrior, estDep).toMinutes();
        if (diff >= 3 && diff <= 14) {
            return (int) diff;
        }
        return 0;
    }

    private int estimateMinutesFromArrivalMsg(String msg, String arvlCd, int fallbackIndex) {
        if (msg != null) {
            Matcher m = Pattern.compile("\\[?(\\d+)\\]?\\s*번째\\s*전역").matcher(msg);
            if (m.find()) {
                int stops = Integer.parseInt(m.group(1));
                return Math.max(2, stops * 3);
            }
            if (msg.contains("전역")) return 3;
            if (msg.contains("진입") || msg.contains("도착")) return 1;
            if (msg.contains("출발")) return 2;
        }
        if ("0".equals(arvlCd) || "1".equals(arvlCd)) return 1;
        if ("3".equals(arvlCd) || "4".equals(arvlCd) || "5".equals(arvlCd)) return 3;
        return Math.max(2, fallbackIndex * 4);
    }

    // 2. 공공데이터포털 국토교통부(TAGO) 열차운행정보 OpenAPI 연동 (KTX · ITX · 무궁화)
    private List<TrainDeparture> fetchKorailTagoRealtimeTrains(String stationName, LocalDate date, LocalTime base) {
        List<TrainDeparture> out = new ArrayList<>();
        String nodeId = resolveTagoStationNodeId(stationName);
        if (nodeId == null) return out;

        try {
            String depDate = date.format(DateTimeFormatter.BASIC_ISO_DATE);
            String key = resolveKorailApiKey();
            String encodedKey = key.contains("%") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);

            String[] targetNodes = stationName.contains("천안아산")
                    ? new String[]{"NAT010000", "NAT014445"}
                    : new String[]{"NAT010032", "NAT030879"};

            for (String arrNodeId : targetNodes) {
                String url = "https://apis.data.go.kr/1613000/TrainInfoService/getStrtpntAlocFndTrainInfo"
                        + "?serviceKey=" + encodedKey
                        + "&pageNo=1&numOfRows=10&_type=json"
                        + "&depPlaceId=" + nodeId
                        + "&arrPlaceId=" + arrNodeId
                        + "&depPlandTime=" + depDate;

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(4))
                        .GET()
                        .build();

                HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() != 200) continue;

                String body = res.body();
                String[] items = body.split("\\{\"arrplacename\"");
                for (int i = 1; i < items.length; i++) {
                    String block = "{\"arrplacename\"" + items[i];
                    String arrName = extractJsonString(block, "arrplacename");
                    String grade = extractJsonString(block, "traingradename");
                    String trainNo = extractJsonString(block, "trainno");
                    String depPland = extractJsonString(block, "depplandtime");

                    if (depPland != null && depPland.length() >= 12) {
                        int hh = Integer.parseInt(depPland.substring(8, 10));
                        int mm = Integer.parseInt(depPland.substring(10, 12));
                        LocalTime depTime = LocalTime.of(hh, mm);
                        if (depTime.isBefore(base)) continue;

                        String dir = ("서울".equals(arrName) || "용산".equals(arrName) || "행신".equals(arrName)) ? "상행" : "하행";
                        String shortType = (grade != null && grade.contains("KTX")) ? "KTX"
                                : (grade != null && grade.contains("ITX")) ? "ITX-새마을" : "무궁화";

                        out.add(new TrainDeparture(
                                shortType,
                                trainNo != null ? trainNo : "",
                                arrName != null ? arrName : "방면",
                                dir,
                                depTime,
                                0,
                                "[국토부 TAGO OpenAPI] " + (trainNo != null ? "열차 #" + trainNo + " " : "") + "정시 운행 예정",
                                true
                        ));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private String resolveTagoStationNodeId(String stationName) {
        if (stationName.contains("천안아산")) return "NAT080045";
        if (stationName.contains("천안역")) return "NAT010971";
        if (stationName.contains("온양온천")) return "NAT080147";
        return null;
    }

    private static String extractJsonString(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) return m.group(1);
        Pattern pNum = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*([0-9]+)");
        Matcher mNum = pNum.matcher(json);
        return mNum.find() ? mNum.group(1) : null;
    }

    private static int extractDelayMinutesFromText(String text, int defaultMin) {
        Matcher m = Pattern.compile("(\\d+)\\s*분").matcher(text);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {}
        }
        return defaultMin;
    }
   
    // 3. 정기 시간표
    private List<TrainDeparture> buildRegularTimetableList(String station, boolean isWeekend) {
        List<TrainDeparture> list = new ArrayList<>();
        if (station.contains("천안아산")) {
            buildCheonanAsanKtxSchedule(list, isWeekend);
        } else if (station.contains("온양온천")) {
            buildOnyangOncheonSchedule(list, isWeekend);
        } else if (station.contains("천안역")) {
            buildLine1AndTrainSchedule(list, true, isWeekend);
        } else {
            buildLine1AndTrainSchedule(list, false, isWeekend);
        }
        return list;
    }

    private void buildLine1AndTrainSchedule(List<TrainDeparture> list, boolean isCheonanStation, boolean isWeekend) {
        int upStep = isWeekend ? 22 : 17;
        LocalTime up = LocalTime.of(5, 42);
        int upIdx = 0;
        while (!up.isAfter(LocalTime.of(23, 20))) {
            boolean isExpress = !isWeekend && (upIdx % 3 == 1) && (up.getHour() >= 7 && up.getHour() <= 21);
            String type = isExpress ? "1호선(급행)" : "1호선";
            String dest = isExpress ? "청량리" : (upIdx % 4 == 0 ? "구로" : "광운대");
            list.add(new TrainDeparture(type, "", dest, "상행", up, 0, "[정기 시간표] 정시 예정", false));
            up = up.plusMinutes(upStep);
            upIdx++;
        }

        int downStep = isWeekend ? 25 : 20;
        LocalTime down = LocalTime.of(6, 12);
        int downIdx = 0;
        while (!down.isAfter(LocalTime.of(23, 45))) {
            boolean isExpress = !isWeekend && (downIdx % 4 == 2) && (down.getHour() >= 8 && down.getHour() <= 20);
            String type = isExpress ? "1호선(급행)" : "1호선";
            list.add(new TrainDeparture(type, "", "신창", "하행", down, 0, "[정기 시간표] 정시 예정", false));
            down = down.plusMinutes(downStep);
            downIdx++;
        }

        if (isCheonanStation) {
            for (int h = 7; h <= 22; h += 2) {
                list.add(new TrainDeparture("ITX-새마을", "", "서울", "상행", LocalTime.of(h, 18), 0, "[정기 시간표] 정시 예정", false));
                list.add(new TrainDeparture("무궁화", "", "부산", "하행", LocalTime.of(h, 44), 0, "[정기 시간표] 정시 예정", false));
            }
        }
    }

    private void buildOnyangOncheonSchedule(List<TrainDeparture> list, boolean isWeekend) {
        int upStep = isWeekend ? 24 : 19;
        LocalTime up = LocalTime.of(5, 31);
        int upIdx = 0;
        while (!up.isAfter(LocalTime.of(23, 10))) {
            boolean isExpress = !isWeekend && (upIdx % 3 == 1) && (up.getHour() >= 7 && up.getHour() <= 20);
            String type = isExpress ? "1호선(급행)" : "1호선";
            String dest = isExpress ? "청량리" : (upIdx % 4 == 0 ? "구로" : "광운대");
            list.add(new TrainDeparture(type, "", dest, "상행", up, 0, "[정기 시간표] 정시 예정", false));
            up = up.plusMinutes(upStep);
            upIdx++;
        }

        int downStep = isWeekend ? 26 : 21;
        LocalTime down = LocalTime.of(6, 24);
        while (!down.isAfter(LocalTime.of(23, 55))) {
            list.add(new TrainDeparture("1호선", "", "신창", "하행", down, 0, "[정기 시간표] 정시 예정", false));
            down = down.plusMinutes(downStep);
        }

        for (int h = 7; h <= 21; h += 2) {
            list.add(new TrainDeparture("무궁화", "", "용산", "상행", LocalTime.of(h, 12), 0, "[정기 시간표] 정시 예정", false));
            list.add(new TrainDeparture("무궁화", "", "익산", "하행", LocalTime.of(h, 48), 0, "[정기 시간표] 정시 예정", false));
        }
    }

    private void buildCheonanAsanKtxSchedule(List<TrainDeparture> list, boolean isWeekend) {
        String[] upDests = {"서울", "용산", "행신", "서울"};
        String[] downDests = {"부산", "광주송정", "동대구", "여수EXPO", "목포"};

        int idx = 0;
        for (int h = 6; h <= 23; h++) {
            list.add(new TrainDeparture("KTX", "", upDests[idx % upDests.length], "상행", LocalTime.of(h, 14), 0, "[정기 시간표] 정시 예정", false));
            if (h < 23) {
                list.add(new TrainDeparture("KTX", "", upDests[(idx + 1) % upDests.length], "상행", LocalTime.of(h, 42), 0, "[정기 시간표] 정시 예정", false));
            }
            list.add(new TrainDeparture("KTX", "", downDests[idx % downDests.length], "하행", LocalTime.of(h, 26), 0, "[정기 시간표] 정시 예정", false));
            if (isWeekend || (h >= 7 && h <= 21)) {
                list.add(new TrainDeparture("KTX", "", downDests[(idx + 2) % downDests.length], "하행", LocalTime.of(h, 53), 0, "[정기 시간표] 정시 예정", false));
            }
            idx++;
        }
    }
}