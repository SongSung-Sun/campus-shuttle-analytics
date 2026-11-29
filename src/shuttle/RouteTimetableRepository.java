package shuttle;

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
import java.util.TreeSet;

// MySQL DB에서 노선 정보 및 시간표를 조회하는 DAO 클래스
public class RouteTimetableRepository {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    // 노선 기본 정보 record
    public record RouteInfo(int routeId, String routeName, String routePath, boolean weekdayOnly, String note) {
        @Override
        public String toString() {
            return routeName + (weekdayOnly ? " [평일전용]" : "");
        }
    }

    // 시간표 행(Row) 데이터 record
    public record ScheduleRow(
            int scheduleId,
            int seqNo,
            LocalTime campusDep,
            LocalTime stationDep,
            String subStopInfo,
            LocalTime campusArr,
            boolean friOperated,
            String specialNote
    ) {
        public String campusDepStr() { return campusDep != null ? campusDep.format(HM) : "X (등교전용)"; }
        public String stationDepStr() { return stationDep != null ? stationDep.format(HM) : "X"; }
        public String campusArrStr() { return campusArr != null ? campusArr.format(HM) : "-"; }
    }

    // 전체 노선 목록 조회
    public List<RouteInfo> findAllRoutes() {
        List<RouteInfo> list = new ArrayList<>();
        String sql = "SELECT route_id, route_name, route_path, weekday_only, note FROM shuttle_route ORDER BY route_id";
        try (Connection conn = DBConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new RouteInfo(
                        rs.getInt("route_id"),
                        rs.getString("route_name"),
                        rs.getString("route_path"),
                        rs.getInt("weekday_only") == 1,
                        rs.getString("note")
                ));
            }
        } catch (SQLException e) {
            System.err.println("[DB 오류] 노선 조회 실패: " + e.getMessage());
        }
        return list;
    }

    // 특정 노선 및 요일 구분(WEEKDAY/SATURDAY/SUNDAY) 시간표 조회
    public List<ScheduleRow> findSchedules(int routeId, String dayType) {
        List<ScheduleRow> list = new ArrayList<>();
        String sql = "SELECT schedule_id, seq_no, campus_dep_time, station_dep_time, " +
                     "sub_stop_info, campus_arr_time, fri_operated, special_note " +
                     "FROM shuttle_timetable WHERE route_id = ? AND day_type = ? ORDER BY seq_no";
        try (Connection conn = DBConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, routeId);
            ps.setString(2, dayType);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Time t1 = rs.getTime("campus_dep_time");
                    Time t2 = rs.getTime("station_dep_time");
                    Time t3 = rs.getTime("campus_arr_time");
                    list.add(new ScheduleRow(
                            rs.getInt("schedule_id"),
                            rs.getInt("seq_no"),
                            t1 != null ? t1.toLocalTime() : null,
                            t2 != null ? t2.toLocalTime() : null,
                            rs.getString("sub_stop_info"),
                            t3 != null ? t3.toLocalTime() : null,
                            rs.getInt("fri_operated") == 1,
                            rs.getString("special_note")
                    ));
                }
            }
        } catch (SQLException e) {
            System.err.println("[DB 오류] 시간표 조회 실패: " + e.getMessage());
        }
        return list;
    }

    // 전체 노선의 08:00 이후 출발 시각을 중복 없이 오름차순으로 조회
    public List<LocalTime> findAllDistinctDepartureTimesFrom08(String dayType, boolean isFriday) {
        TreeSet<LocalTime> times = new TreeSet<>();
        String sql = "SELECT campus_dep_time, station_dep_time, fri_operated FROM shuttle_timetable WHERE day_type = ?";
        try (Connection conn = DBConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dayType);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (isFriday && "WEEKDAY".equals(dayType) && rs.getInt("fri_operated") == 0) {
                        continue;
                    }
                    Time tCampus = rs.getTime("campus_dep_time");
                    Time tStation = rs.getTime("station_dep_time");
                    LocalTime dep = (tCampus != null) ? tCampus.toLocalTime()
                                  : (tStation != null ? tStation.toLocalTime() : null);
                    if (dep != null && !dep.isBefore(LocalTime.of(8, 0))) {
                        times.add(dep);
                    }
                }
            }
        } catch (SQLException e) {
            System.err.println("[DB 오류] 출발 시각 조회 실패: " + e.getMessage());
        }
        return new ArrayList<>(times);
    }

    // 날짜에 해당하는 DB 요일 코드 반환
    public static String resolveDayType(LocalDate date) {
        if (date.equals(LocalDate.of(2026, 10, 5))) return "SUNDAY";
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY) return "SATURDAY";
        if (dow == DayOfWeek.SUNDAY) return "SUNDAY";
        return "WEEKDAY";
    }
}