package shuttle;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// "지역명,nx,ny" 형식의 텍스트 파일을 읽어 Region 리스트로 변환하는 유틸리티
public class RegionReader {

    // UTF-8로 우선 시도하고 인코딩 오류 시 MS949로 재시도
    public static List<Region> read(Path file) throws IOException {
        try {
            return read(file, StandardCharsets.UTF_8);
        } catch (MalformedInputException e) {
            return read(file, Charset.forName("MS949"));
        }
    }

    public static List<Region> read(Path file, Charset cs) throws IOException {
        List<Region> list = new ArrayList<>();
        try (BufferedReader br = Files.newBufferedReader(file, cs)) {
            String line;
            int no = 0;
            while ((line = br.readLine()) != null) {
                no++;
                // 첫 줄 UTF-8 BOM 문자 제거
                if (no == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
                line = line.trim();
                if (line.isEmpty()) continue;

                String[] p = line.split(",");
                if (p.length < 3) continue;
                try {
                    list.add(new Region(p[0].trim(), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())));
                } catch (NumberFormatException ignored) {
                    // 좌표 숫자가 올바르지 않은 행은 건너뜀
                }
            }
        }
        return list;
    }

    // 이름 완전 일치 우선 검색 후 단일 부분 일치 검색
    public static Region find(List<Region> regions, String name) {
        String q = name.trim();
        for (Region r : regions) {
            if (r.getName().equals(q)) return r;
        }
        Region only = null;
        for (Region r : regions) {
            if (r.getName().contains(q)) {
                if (only != null) return null;
                only = r;
            }
        }
        return only;
    }

    // 검색어 토큰이 많이 포함된 순서대로 후보 지역 축소 반환
    public static List<Region> candidates(List<Region> regions, String input, int limit) {
        String[] tokens = input.trim().split("\\s+");
        List<Region> scored = new ArrayList<>();
        for (Region r : regions) {
            if (score(r, tokens) > 0) scored.add(r);
        }
        scored.sort(Comparator.comparingInt((Region r) -> score(r, tokens)).reversed());
        return scored.size() > limit ? scored.subList(0, limit) : scored;
    }

    private static int score(Region r, String[] tokens) {
        int s = 0;
        for (String t : tokens) {
            if (!t.isEmpty() && r.getName().contains(t)) s++;
        }
        return s;
    }
}
