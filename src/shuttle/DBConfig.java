package shuttle;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

// MySQL 데이터베이스 연결 설정 유틸리티
public final class DBConfig {
	private static final String URL = "";
	private static final String USER = "YOUR_DB_USER";
    private static final String PASS = "YOUR_DB_PASSWORD";

    private DBConfig() {}

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }
}