package com.hospital.management;

import com.hospital.management.entity.Doctor;
import com.hospital.management.service.DoctorService;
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
 * Doctor 基础 CRUD 验证：VARCHAR 业务编号主键（IdType.INPUT）。
 * 测试在事务中执行，方法结束后自动回滚，不留下临时数据。
 */
@SpringBootTest
@Transactional
class DoctorCrudTest {

    /** 临时测试工号，与初始化数据 D001-D006 不冲突 */
    private static final String TEST_DOCTOR_NO = "TDOC000001";

    @Autowired
    private DoctorService doctorService;

    @Test
    @DisplayName("Doctor 字符串主键 save/getById/list/updateById/removeById 全部可用")
    void crudWithInputStringPrimaryKey() {
        Doctor doctor = new Doctor();
        doctor.setDoctorNo(TEST_DOCTOR_NO);
        doctor.setName("测试医生");
        doctor.setTitle("住院医师");

        // 1. save：应用提供的业务编号写入数据库
        assertTrue(doctorService.save(doctor), "save 应返回 true");

        // 2. getById：能用字符串主键查回
        Doctor loaded = doctorService.getById(TEST_DOCTOR_NO);
        assertNotNull(loaded, "按 doctorNo 应能查询到新增记录");
        assertEquals(TEST_DOCTOR_NO, loaded.getDoctorNo());
        assertEquals("测试医生", loaded.getName());
        assertEquals("住院医师", loaded.getTitle());

        // 3. list：列表中包含该记录
        assertTrue(doctorService.list().stream()
                        .anyMatch(item -> TEST_DOCTOR_NO.equals(item.getDoctorNo())),
                "list 结果应包含新增医生");

        // 4-5. 修改合法字段并 updateById
        loaded.setTitle("主治医师");
        assertTrue(doctorService.updateById(loaded), "updateById 应返回 true");

        // 6. 再次查询确认修改生效
        assertEquals("主治医师", doctorService.getById(TEST_DOCTOR_NO).getTitle());

        // 7. removeById
        assertTrue(doctorService.removeById(TEST_DOCTOR_NO), "removeById 应返回 true");

        // 8. 再次查询确认记录不存在
        assertNull(doctorService.getById(TEST_DOCTOR_NO), "删除后应查不到记录");
    }
}
