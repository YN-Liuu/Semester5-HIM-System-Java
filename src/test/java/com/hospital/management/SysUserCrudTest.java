package com.hospital.management;

import com.hospital.management.entity.SysUser;
import com.hospital.management.service.SysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SysUser 基础 CRUD 验证：BIGINT 自增主键（IdType.AUTO）。
 * 项目未引入 Spring Security，无法使用 BCryptPasswordEncoder，
 * 因此复用初始化脚本中已存在的真实 BCrypt 哈希，保证不出现明文密码。
 * 测试在事务中执行，方法结束后自动回滚。
 */
@SpringBootTest
@Transactional
class SysUserCrudTest {

    /** 临时测试用户名，与初始化账号不冲突 */
    private static final String TEST_USERNAME = "test_admin_tmp_001";

    /** $2y$10$ 前缀、60 字符的真实 BCrypt 哈希，取自初始化脚本 */
    private static final String BCRYPT_HASH =
            "$2y$10$7Pc..RVSR4D5/21Fmyicge.e/t7uDELubWN9MP/TBFIb9/HJUB2mq";

    @Autowired
    private SysUserService sysUserService;

    @Test
    @DisplayName("SysUser 自增主键 save 回填/id/list/updateById/removeById 全部可用")
    void crudWithAutoIncrementPrimaryKey() {
        SysUser user = new SysUser();
        user.setUsername(TEST_USERNAME);
        user.setPassword(BCRYPT_HASH);
        user.setRole("ADMIN");
        user.setStatus(1);

        // 1-3. save：不手动设置 id
        assertTrue(sysUserService.save(user), "save 应返回 true");

        // 4. 检查自增主键回填
        assertNotNull(user.getId(), "自增主键必须回填到实体");
        assertTrue(user.getId() > 0L, "回填的主键应大于 0");

        // 5. getById
        SysUser loaded = sysUserService.getById(user.getId());
        assertNotNull(loaded, "按回填的 id 应能查询到记录");
        assertEquals(TEST_USERNAME, loaded.getUsername());
        assertEquals("ADMIN", loaded.getRole());
        assertEquals(BCRYPT_HASH, loaded.getPassword(), "密码应为 BCrypt 哈希原文");
        assertNull(loaded.getDoctorNo(), "ADMIN 不关联 doctor_no");
        assertNull(loaded.getNurseNo(), "ADMIN 不关联 nurse_no");
        assertNull(loaded.getAdmissionNo(), "ADMIN 不关联 admission_no");

        // 6. list 验证记录存在
        assertTrue(sysUserService.list().stream()
                        .anyMatch(item -> user.getId().equals(item.getId())),
                "list 结果应包含新增用户");

        // 7-8. 修改合法字段并 updateById（status 允许 0/1）
        loaded.setStatus(0);
        assertTrue(sysUserService.updateById(loaded), "updateById 应返回 true");

        // 9. 再次查询确认修改生效
        assertEquals(Integer.valueOf(0), sysUserService.getById(user.getId()).getStatus());

        // 10. removeById
        assertTrue(sysUserService.removeById(user.getId()), "removeById 应返回 true");

        // 11. 再次查询确认记录不存在
        assertNull(sysUserService.getById(user.getId()), "删除后应查不到记录");
    }
}
