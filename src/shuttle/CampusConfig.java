package shuttle;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

// 대학교 · 기업 · 기관 통근 셔틀 어디든 적용 가능한 범용 환경 설정 클래스
public final class CampusConfig {

    private static final String CONFIG_FILE = "config.properties";
    private static final Properties props = new Properties();

    static {
        reload();
    }

    private CampusConfig() {}

    public static synchronized void reload() {
        props.clear();
        try (FileInputStream fis = new FileInputStream(CONFIG_FILE)) {
            props.load(fis);
        } catch (IOException ignored) {
            // 설정 파일 미존재 시 범용 기본값 사용
        }
    }

    public static String getOrgName() {
        return props.getProperty("org.name", "통합 셔틀버스 운행센터").trim();
    }

    public static String getHubName() {
        return props.getProperty("org.hub.name", "본관 / 캠퍼스 정류장").trim();
    }

    public static String getRegionName() {
        return props.getProperty("org.region.name", "운행 권역").trim();
    }

    public static int getBusCapacity() {
        try {
            int cap = Integer.parseInt(props.getProperty("shuttle.capacity", "40").trim());
            return cap > 0 ? cap : 40;
        } catch (NumberFormatException e) {
            return 40;
        }
    }

    public static String getContactInfo() {
        return props.getProperty(
                "shuttle.contact",
                "운행 관리실 및 배차 문의: 내선/대표번호 안내 · 탑승장소: 각 거점 지정 승강장"
        ).trim();
    }

    // UI 설정 다이얼로그에서 기관명·거점명·정원 변경 시 저장
    public static synchronized void saveOrgSettings(String orgName, String hubName, String regionName, int capacity, String contact) {
        props.setProperty("org.name", orgName);
        props.setProperty("org.hub.name", hubName);
        props.setProperty("org.region.name", regionName);
        props.setProperty("shuttle.capacity", String.valueOf(capacity));
        props.setProperty("shuttle.contact", contact);
        try (FileOutputStream fos = new FileOutputStream(CONFIG_FILE)) {
            props.store(fos, "Universal Shuttle Analytics System Configuration");
        } catch (IOException ignored) {
        }
    }
}