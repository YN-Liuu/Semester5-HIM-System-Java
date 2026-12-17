package com.hospital.management;

import com.hospital.management.entity.Assistance;
import com.hospital.management.service.AssistanceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 手术协助 Service 层业务校验测试。
 * 写操作全部在测试事务内执行并回滚，不污染初始化数据中的 12 条协助记录。
 * 该表没有自动编号，测试使用的临时编号统一以 T 前缀区分。
 */
@SpringBootTest
class AssistanceServiceTest {

    /** 主刀医生为 D002 的手术，已存在 D004（医生）与 N002（护士）协助 */
    private static final String SURGERY_NO = "S20261204002";

    /** 主刀医生为 D003 的手术，已存在 D004、N001、N003 协助 */
    private static final String SURGERY_WITH_ASSISTANCE = "S20261202001";

    @Autowired
    private AssistanceService assistanceService;

    // ================= 新增：正常场景 =================

    @Test
    @Transactional
    @DisplayName("新增医生协助成功")
    void createDoctorAssistance() {
        Assistance created = assistanceService.createAssistance("TAS101", SURGERY_NO, "D001", null, "第一助手");

        assertEquals("TAS101", created.getAssistanceNo());
        Assistance saved = assistanceService.getById("TAS101");
        assertNotNull(saved, "协助记录应写入数据库");
        assertEquals(SURGERY_NO, saved.getSurgeryNo());
        assertEquals("D001", saved.getDoctorNo());
        assertNull(saved.getNurseNo());
        assertEquals("第一助手", saved.getRole());
        assertEquals(3, assistanceService.countBySurgery(SURGERY_NO), "该手术协助记录应从 2 条变为 3 条");
    }

    @Test
    @Transactional
    @DisplayName("新增护士协助成功")
    void createNurseAssistance() {
        assistanceService.createAssistance("TAS102", SURGERY_NO, null, "N005", "巡回护士");

        Assistance saved = assistanceService.getById("TAS102");
        assertNotNull(saved, "协助记录应写入数据库");
        assertEquals(SURGERY_NO, saved.getSurgeryNo());
        assertNull(saved.getDoctorNo());
        assertEquals("N005", saved.getNurseNo());
        assertEquals("巡回护士", saved.getRole());
    }

    // ================= 新增：人员类型与二选一 =================

    @Test
    @DisplayName("医生不能使用护士角色")
    void doctorWithNurseRoleRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS103", SURGERY_NO, "D001", null, "器械护士"));
        assertTrue(ex.getMessage().contains("第一助手或第二助手"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS103"), "校验失败不应写入数据库");
    }

    @Test
    @DisplayName("护士不能使用医生角色")
    void nurseWithDoctorRoleRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS104", SURGERY_NO, null, "N005", "第一助手"));
        assertTrue(ex.getMessage().contains("器械护士或巡回护士"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS104"));
    }

    @Test
    @DisplayName("医生与护士同时为空被拒绝")
    void bothAssistantEmptyRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS105", SURGERY_NO, null, null, "第一助手"));
        assertTrue(ex.getMessage().contains("必须且只能关联一名医生或一名护士"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS105"));
    }

    @Test
    @DisplayName("医生与护士同时非空被拒绝")
    void bothAssistantPresentRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS106", SURGERY_NO, "D001", "N005", "第一助手"));
        assertTrue(ex.getMessage().contains("必须且只能关联一名医生或一名护士"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS106"));
    }

    // ================= 新增：关联编号有效性 =================

    @Test
    @DisplayName("手术编号不存在时拒绝新增")
    void missingSurgeryRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.createAssistance("TAS107", "S-NOT-EXIST", "D001", null, "第一助手"));
        assertTrue(ex.getMessage().contains("不存在"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS107"));
    }

    @Test
    @DisplayName("医生编号不存在时拒绝新增")
    void missingDoctorRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS108", SURGERY_NO, "D999", null, "第一助手"));
        assertTrue(ex.getMessage().contains("医生 D999 不存在"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS108"));
    }

    @Test
    @DisplayName("护士编号不存在时拒绝新增")
    void missingNurseRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS109", SURGERY_NO, null, "N999", "器械护士"));
        assertTrue(ex.getMessage().contains("护士 N999 不存在"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS109"));
    }

    // ================= 新增：主刀兼任与重复关联 =================

    @Test
    @DisplayName("主刀医生不能作为本台手术的协助医生")
    void surgeonCannotAssistOwnSurgery() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.createAssistance("TAS110", SURGERY_WITH_ASSISTANCE, "D003", null, "第二助手"));
        assertTrue(ex.getMessage().contains("主刀医生"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS110"));
    }

    @Test
    @DisplayName("同一手术重复添加同一医生被拒绝")
    void duplicateDoctorRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.createAssistance("TAS111", SURGERY_WITH_ASSISTANCE, "D004", null, "第二助手"));
        assertTrue(ex.getMessage().contains("不能重复添加"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS111"));
    }

    @Test
    @DisplayName("同一手术重复添加同一护士被拒绝，即使角色不同")
    void duplicateNurseRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.createAssistance("TAS112", SURGERY_WITH_ASSISTANCE, null, "N001", "巡回护士"));
        assertTrue(ex.getMessage().contains("不能重复添加"), "实际提示：" + ex.getMessage());
        assertNull(assistanceService.getById("TAS112"));
        assertEquals(3, assistanceService.countBySurgery(SURGERY_WITH_ASSISTANCE), "协助记录数量不应变化");
    }

    @Test
    @DisplayName("协助编号重复被拒绝")
    void duplicateAssistanceNoRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.createAssistance("A0001", SURGERY_NO, "D001", null, "第一助手"));
        assertTrue(ex.getMessage().contains("已存在"), "实际提示：" + ex.getMessage());
        Assistance original = assistanceService.getById("A0001");
        assertEquals(SURGERY_WITH_ASSISTANCE, original.getSurgeryNo(), "原记录不应被覆盖");
        assertEquals("D004", original.getDoctorNo());
        assertEquals("第一助手", original.getRole());
    }

    @Test
    @DisplayName("协助编号超长被拒绝")
    void tooLongAssistanceNoRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS123456789012345678", SURGERY_NO, "D001", null, "第一助手"));
        assertTrue(ex.getMessage().contains("长度不能超过 20"), "实际提示：" + ex.getMessage());
    }

    @Test
    @DisplayName("协助角色为空被拒绝")
    void blankRoleRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.createAssistance("TAS113", SURGERY_NO, "D001", null, "   "));
        assertTrue(ex.getMessage().contains("协助角色不能为空"), "实际提示：" + ex.getMessage());
    }

    // ================= 编辑：只允许修改角色 =================

    @Test
    @Transactional
    @DisplayName("正常修改医生协助角色")
    void updateDoctorRole() {
        // A0001：S20261202001 的医生协助（D004，第一助手）
        assistanceService.updateAssistanceRole("A0001", "第二助手");

        Assistance updated = assistanceService.getById("A0001");
        assertEquals("第二助手", updated.getRole());
        assertEquals(SURGERY_WITH_ASSISTANCE, updated.getSurgeryNo(), "手术关联不得变化");
        assertEquals("D004", updated.getDoctorNo(), "人员关联不得变化");
        assertNull(updated.getNurseNo());
    }

    @Test
    @Transactional
    @DisplayName("正常修改护士协助角色")
    void updateNurseRole() {
        // A0002：S20261202001 的护士协助（N001，器械护士）
        assistanceService.updateAssistanceRole("A0002", "巡回护士");

        Assistance updated = assistanceService.getById("A0002");
        assertEquals("巡回护士", updated.getRole());
        assertEquals(SURGERY_WITH_ASSISTANCE, updated.getSurgeryNo(), "手术关联不得变化");
        assertNull(updated.getDoctorNo());
        assertEquals("N001", updated.getNurseNo(), "人员关联不得变化");
    }

    @Test
    @Transactional
    @DisplayName("修改后的角色不符合人员类型被拒绝")
    void updateRoleMismatchRejected() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.updateAssistanceRole("A0001", "器械护士"));
        assertTrue(ex.getMessage().contains("第一助手或第二助手"), "实际提示：" + ex.getMessage());
        assertEquals("第一助手", assistanceService.getById("A0001").getRole(), "角色应保持原值");

        IllegalArgumentException nurseEx = assertThrows(IllegalArgumentException.class,
                () -> assistanceService.updateAssistanceRole("A0002", "第一助手"));
        assertTrue(nurseEx.getMessage().contains("器械护士或巡回护士"), "实际提示：" + nurseEx.getMessage());
        assertEquals("器械护士", assistanceService.getById("A0002").getRole(), "角色应保持原值");
    }

    @Test
    @Transactional
    @DisplayName("编辑不存在的协助记录被拒绝")
    void updateMissingAssistanceRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> assistanceService.updateAssistanceRole("A-NOT-EXIST", "第一助手"));
        assertTrue(ex.getMessage().contains("不存在"), "实际提示：" + ex.getMessage());
    }

    @Test
    @Transactional
    @DisplayName("编辑只改变角色，不得更换手术与人员关联")
    void updateOnlyTouchesRole() {
        Assistance before = assistanceService.getById("A0004");

        assistanceService.updateAssistanceRole("A0004", "第二助手");

        Assistance after = assistanceService.getById("A0004");
        assertEquals("第二助手", after.getRole());
        assertEquals(before.getSurgeryNo(), after.getSurgeryNo(), "手术编号不得变化");
        assertEquals(before.getDoctorNo(), after.getDoctorNo(), "协助医生不得变化");
        assertEquals(before.getNurseNo(), after.getNurseNo(), "协助护士不得变化");
        assertEquals(before.getAssistanceNo(), after.getAssistanceNo(), "协助编号不得变化");
    }

    // ================= 查询能力 =================

    @Test
    @DisplayName("按手术统计协助记录数量")
    void countBySurgeryWorks() {
        assertEquals(3, assistanceService.countBySurgery(SURGERY_WITH_ASSISTANCE));
        assertEquals(2, assistanceService.countBySurgery(SURGERY_NO));
        assertEquals(0, assistanceService.countBySurgery("S-NOT-EXIST"));
        assertEquals(0, assistanceService.countBySurgery(null));
    }

    @Test
    @DisplayName("判断医生或护士是否已参与指定手术")
    void assistingChecksWork() {
        assertTrue(assistanceService.isDoctorAssisting(SURGERY_WITH_ASSISTANCE, "D004"));
        assertFalse(assistanceService.isDoctorAssisting(SURGERY_WITH_ASSISTANCE, "D001"));
        assertTrue(assistanceService.isNurseAssisting(SURGERY_WITH_ASSISTANCE, "N001"));
        assertFalse(assistanceService.isNurseAssisting(SURGERY_WITH_ASSISTANCE, "N004"));
        assertFalse(assistanceService.isDoctorAssisting(SURGERY_NO, "D001"));
        assertFalse(assistanceService.isNurseAssisting(SURGERY_NO, "N005"));
        assertFalse(assistanceService.isDoctorAssisting(null, "D004"));
        assertFalse(assistanceService.isNurseAssisting(SURGERY_NO, null));
    }
}
