package com.hospital.management;

import com.alibaba.druid.pool.DruidDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据库安全校验：确认实际连接的是隔离测试库，而不是本机默认 MySQL。
 * 该测试只做只读查询，不写入任何数据。
 */
@SpringBootTest
class DatabaseSafetyTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("实际生效的 JDBC URL 必须指向隔离库 3307 且数据库名为 hospital_management")
    void effectiveJdbcUrlMustPointToIsolatedDatabase() {
        String url = ((DruidDataSource) dataSource).getUrl();
        assertTrue(url.contains(":3307/"), "实际连接的端口必须是隔离库 3307，当前 URL 不含 :3307/");
        assertTrue(url.contains("/hospital_management"), "数据库名必须是 hospital_management");
        assertFalse(url.contains(":3306/"), "禁止连接本机默认 MySQL 3306");
    }

    @Test
    @DisplayName("服务端自报端口与当前库名必须与隔离库一致")
    void serverPortAndSchemaMustMatchIsolatedDatabase() {
        Integer port = jdbcTemplate.queryForObject("SELECT @@port", Integer.class);
        String schema = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
        assertEquals(3307, port.intValue(), "服务端端口必须是 3307");
        assertEquals("hospital_management", schema);
    }
}
