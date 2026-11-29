package shuttle;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 웹 시간표 HTML 페이지에서 표(tr/td) 텍스트를 파싱하는 유틸리티
public class ShuttleTimetableParser {

    // 지정된 URL의 HTML 테이블 데이터를 파싱하여 출력
    public static void parseUrl(String url) {
        try {
            HttpClient client = HttpClient.newBuilder()
                    .sslContext(createTrustAllSslContext())
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                System.err.println("페이지 요청 실패: HTTP " + response.statusCode());
                return;
            }

            String html = response.body();
            Pattern trPattern = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern cellPattern = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

            Matcher trMatcher = trPattern.matcher(html);
            while (trMatcher.find()) {
                Matcher cellMatcher = cellPattern.matcher(trMatcher.group(1));
                StringBuilder rowText = new StringBuilder();
                while (cellMatcher.find()) {
                    String text = cellMatcher.group(1)
                            .replaceAll("<[^>]+>", " ")
                            .replace("&nbsp;", " ")
                            .replace("&amp;", "&")
                            .replaceAll("\\s+", " ")
                            .trim();
                    rowText.append(text).append("\t");
                }
                if (!rowText.isEmpty()) {
                    System.out.println(rowText);
                }
            }
        } catch (Exception e) {
            System.err.println("시간표 파싱 오류: " + e.getMessage());
        }
    }

    private static SSLContext createTrustAllSslContext() throws Exception {
        TrustManager[] trustAll = new TrustManager[]{
            new X509TrustManager() {
                @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                @Override public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                @Override public void checkServerTrusted(X509Certificate[] certs, String authType) {}
            }
        };
        SSLContext sc = SSLContext.getInstance("TLS");
        sc.init(null, trustAll, new SecureRandom());
        return sc;
    }
}
