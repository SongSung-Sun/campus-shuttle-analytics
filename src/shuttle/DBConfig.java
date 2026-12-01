package shuttle;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

// MySQL 데이터베이스 연결 설정 유틸리티
public final class DBConfig {
	private static final String URL = "jdbc:mysql://localhost:3306/sunmoon_shuttle?serverTimezone=Asia/Seoul&characterEncoding=UTF-8";
	private static final String USER = "root";
    private static final String PASS = "gyg1320";

    private DBConfig() {}

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }
}