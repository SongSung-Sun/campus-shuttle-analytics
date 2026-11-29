package shuttle;

// 행정구역명과 기상청 격자 좌표(nx, ny)를 보관하는 데이터 클래스
public class Region {
    private final String name;
    private final int nx;
    private final int ny;

    public Region(String name, int nx, int ny) {
        this.name = name;
        this.nx = nx;
        this.ny = ny;
    }

    public String getName() { return name; }
    public int getNx() { return nx; }
    public int getNy() { return ny; }

    @Override
    public String toString() {
        return name + " (" + nx + "," + ny + ")";
    }
}
