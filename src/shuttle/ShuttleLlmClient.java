package shuttle;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

//AI 셔틀 비서용 LLM API 호출 클라이언트
public class ShuttleLlmClient {
	private static final String API_URL = "https://llm.deepaibit.com/v1/chat/completions";
	private static final String DEFAULT_MODEL = "gemma-4-26b";
	private static final String FALLBACK_API_KEY = "sk-d1TNM0JvIdXiUnHEHAWVzw";

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private String resolveApiKey() {
        String envKey = System.getenv("SHUTTLE_LLM_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        return FALLBACK_API_KEY.trim();
    }

    // 시스템 프롬프트와 사용자 질문을 전송하여 AI 응답 텍스트 반환
    public String chat(String model, String systemPrompt, String userMessage, int maxTokens) throws Exception {
        String apiKey = resolveApiKey();
        if (apiKey.isEmpty()) {
            throw new IllegalStateException("LLM API 키가 설정되지 않았습니다.");
        }

        String useModel = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
        String jsonBody = "{"
                + "\"model\":\"" + escapeJson(useModel) + "\","
                + "\"messages\":["
                + "{\"role\":\"system\",\"content\":\"" + escapeJson(systemPrompt) + "\"},"
                + "{\"role\":\"user\",\"content\":\"" + escapeJson(userMessage) + "\"}"
                + "],"
                + "\"max_tokens\":" + maxTokens + ","
                + "\"temperature\":0.4,"
                + "\"stream\":false"
                + "}";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_URL))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("LLM API 오류 (HTTP " + response.statusCode() + ")");
        }

        return extractAssistantContent(response.body());
    }

    // 응답 JSON 문자열에서 choices[0].message.content 값 추출
    private static String extractAssistantContent(String json) {
        int choicesIdx = json.indexOf("\"choices\"");
        if (choicesIdx < 0) return json;
        int msgIdx = json.indexOf("\"message\"", choicesIdx);
        if (msgIdx < 0) return json;
        int contentKeyIdx = json.indexOf("\"content\"", msgIdx);
        if (contentKeyIdx < 0) return json;
        int colonIdx = json.indexOf(':', contentKeyIdx);
        int startQuote = json.indexOf('"', colonIdx + 1);
        if (startQuote < 0) return json;

        StringBuilder sb = new StringBuilder();
        boolean escape = false;
        for (int i = startQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escape) {
                switch (c) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 < json.length()) {
                            String hex = json.substring(i + 1, i + 5);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                sb.append("\\u").append(hex);
                                i += 4;
                            }
                        }
                    }
                    default -> sb.append(c);
                }
                escape = false;
            } else if (c == '\\') {
                escape = true;
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }
}