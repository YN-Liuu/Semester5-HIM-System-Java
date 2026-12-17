package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Surgery;
import com.hospital.management.service.SurgeryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 手术管理 Controller 测试：角色路由、数据范围、详情二次授权与增删改校验。
 * 模板已在本阶段创建，断言可以覆盖真实渲染结果。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SurgeryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SurgeryService surgeryService;

    // ================= 权限与数据范围 =================

    @Test
    @DisplayName("匿名访问手术列表跳转登录页")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/surgeries"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 能查询全部手术")
    void adminSeesAllSurgeries() throws Exception {
        mockMvc.perform(get("/surgeries").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("surgery/list"))
                .andExpect(model().attribute("surgeries", hasSize(5)))
                .andExpect(model().attribute("canManage", true));
    }

    @Test
    @DisplayName("DOCTOR 能看到本人主刀的手术")
    void doctorSeesOwnSurgery() throws Exception {
        mockMvc.perform(get("/surgeries").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("surgeries", hasSize(1)))
                .andExpect(model().attribute("canManage", false));
        assertTrue(surgeryNumbersFor("DOCTOR", "D001").contains("S20261206003"));
    }

    @Test
    @DisplayName("DOCTOR 能看到本人作为协助医生参与的手术")
    void doctorSeesAssistedSurgery() throws Exception {
        // D005 没有主刀手术，仅在 S20261210004 中担任第一助手
        mockMvc.perform(get("/surgeries").session(sessionOf("DOCTOR", "D005")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("surgeries", hasSize(1)));
        assertEquals(List.of("S20261210004"), surgeryNumbersFor("DOCTOR", "D005"));
    }

    @Test
    @DisplayName("DOCTOR 看不到完全无关的手术")
    void doctorCannotSeeUnrelatedSurgery() throws Exception {
        List<String> numbers = surgeryNumbersFor("DOCTOR", "D001");
        assertEquals(List.of("S20261206003"), numbers);
        assertTrue(!numbers.contains("S20261202001") && !numbers.contains("S20261126005")
                && !numbers.contains("S20261204002") && !numbers.contains("S20261210004"), "实际：" + numbers);
    }

    @Test
    @DisplayName("NURSE 只看到本人实际协助的手术")
    void nurseSeesAssistedSurgeries() throws Exception {
        List<String> numbers = surgeryNumbersFor("NURSE", "N001");
        assertEquals(3, numbers.size(), "实际：" + numbers);
        assertTrue(numbers.containsAll(List.of("S20261126005", "S20261202001", "S20261206003")));
    }

    @Test
    @DisplayName("NURSE 不会因固定归属手术室而看到未参与的手术")
    void nurseScopeIgnoresRoomNo() throws Exception {
        // N001 固定归属 OR01，但 S20261206003 在 OR02，她参与了这台手术，应可见
        assertTrue(surgeryNumbersFor("NURSE", "N001").contains("S20261206003"));
        // N006 固定归属 OR03，未参与任何手术，列表必须为空
        assertEquals(0, surgeryNumbersFor("NURSE", "N006").size());
    }

    @Test
    @DisplayName("NURSE 没有协助记录时列表为空")
    void nurseWithoutAssistanceSeesEmpty() throws Exception {
        mockMvc.perform(get("/surgeries").session(sessionOf("NURSE", "N006")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("surgeries", hasSize(0)));
    }

    @Test
    @DisplayName("DOCTOR 查看非本人相关手术详情被拒")
    void doctorDetailForbidden() throws Exception {
        mockMvc.perform(get("/surgeries/S20261202001").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries"))
                .andExpect(flash().attribute("error", containsString("无权查看手术记录")));
    }

    @Test
    @DisplayName("NURSE 查看未参与的手术详情被拒")
    void nurseDetailForbidden() throws Exception {
        mockMvc.perform(get("/surgeries/S20261204002").session(sessionOf("NURSE", "N001")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries"))
                .andExpect(flash().attribute("error", containsString("无权查看手术记录")));
    }

    @Test
    @DisplayName("DOCTOR 查看本人协助的手术详情成功")
    void doctorAssistedDetailAllowed() throws Exception {
        mockMvc.perform(get("/surgeries/S20261210004").session(sessionOf("DOCTOR", "D005")))
                .andExpect(status().isOk())
                .andExpect(view().name("surgery/detail"))
                .andExpect(model().attribute("surgery", org.hamcrest.Matchers.hasProperty("surgeryNo",
                        org.hamcrest.Matchers.is("S20261210004"))));
    }

    @Test
    @DisplayName("不存在的手术给出友好提示")
    void missingSurgeryHandled() throws Exception {
        mockMvc.perform(get("/surgeries/S-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("PATIENT 访问手术列表返回 403")
    void patientForbidden() throws Exception {
        mockMvc.perform(get("/surgeries").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("非 ADMIN 的四类管理请求全部 403")
    void nonAdminManageForbidden() throws Exception {
        for (String[] account : new String[][]{{"DOCTOR", "D001"}, {"NURSE", "N001"}, {"PATIENT", "ZY20261201001"}}) {
            MockHttpSession session = sessionOf(account[0], account[1]);

            mockMvc.perform(get("/surgeries/manage/new").session(session))
                    .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
            mockMvc.perform(post("/surgeries/manage/save").session(session)
                            .param("surgeryNo", "TSY999").param("type", "越权")
                            .param("surgeryDate", "2026-12-20").param("cost", "100"))
                    .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
            mockMvc.perform(post("/surgeries/manage/edit").session(session)
                            .param("surgeryNo", "S20261202001").param("type", "越权")
                            .param("surgeryDate", "2026-12-20").param("cost", "100")
                            .param("roomNo", "OR01").param("doctorNo", "D001"))
                    .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
            mockMvc.perform(post("/surgeries/manage/delete/S20261202001").session(session))
                    .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        }
        assertNotNull(surgeryService.getById("S20261202001"), "越权删除不应生效");
        assertNull(surgeryService.getById("TSY999"), "越权新增不应生效");
    }

    // ================= 新增 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 新增合法手术成功")
    void adminCreatesSurgery() throws Exception {
        mockMvc.perform(post("/surgeries/manage/save").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "TSY001")
                        .param("type", "测试手术")
                        .param("surgeryDate", "2026-12-20")
                        .param("startTime", "09:00")
                        .param("cost", "1200.50")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D001")
                        .param("admissionNo", "ZY20261201001"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries/TSY001"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        Surgery created = surgeryService.getById("TSY001");
        assertNotNull(created);
        assertEquals("测试手术", created.getType());
        assertEquals("ZY20261201001", created.getAdmissionNo());
    }

    @Test
    @Transactional
    @DisplayName("负数费用与超过两位小数的费用被拒绝")
    void invalidCostRejected() throws Exception {
        assertCreateRejected("TSY002", "2026-12-20", "09:00", "-1", "OR01", "D001", "ZY20261201001", "不能为负数");
        assertCreateRejected("TSY003", "2026-12-20", "09:00", "12.345", "OR01", "D001", "ZY20261201001", "两位小数");
    }

    @Test
    @Transactional
    @DisplayName("不存在的手术室、医生、患者被拒绝")
    void missingReferencesRejected() throws Exception {
        assertCreateRejected("TSY004", "2026-12-20", "09:00", "100", "OR-NONE", "D001", "ZY20261201001", "手术室");
        assertCreateRejected("TSY005", "2026-12-20", "09:00", "100", "OR01", "D-NONE", "ZY20261201001", "医生");
        assertCreateRejected("TSY006", "2026-12-20", "09:00", "100", "OR01", "D001", "ZY-NONE", "住院记录");
    }

    @Test
    @Transactional
    @DisplayName("手术日期早于入院日期被拒绝")
    void stayPeriodRejected() throws Exception {
        assertCreateRejected("TSY007", "2026-11-01", "09:00", "100", "OR01", "D001", "ZY20261201001",
                "不能早于入院日期");
    }

    @Test
    @Transactional
    @DisplayName("同一手术室同日同时刻冲突被拒绝")
    void roomConflictRejected() throws Exception {
        assertCreateRejected("TSY008", "2026-12-02", "09:00", "100", "OR01", "D001", "ZY20261201001", "已有其他手术");
    }

    @Test
    @Transactional
    @DisplayName("主刀医生同日同时刻冲突被拒绝")
    void doctorConflictRejected() throws Exception {
        assertCreateRejected("TSY009", "2026-12-02", "09:00", "100", "OR03", "D003", "ZY20261201001", "已有其他主刀手术");
    }

    @Test
    @Transactional
    @DisplayName("不同开始时间允许保存")
    void differentStartTimeAllowed() throws Exception {
        mockMvc.perform(post("/surgeries/manage/save").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "TSY010")
                        .param("type", "错峰手术")
                        .param("surgeryDate", "2026-12-02")
                        .param("startTime", "10:30")
                        .param("cost", "100")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D001")
                        .param("admissionNo", "ZY20261201001"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries/TSY010"));
        assertNotNull(surgeryService.getById("TSY010"));
    }

    @Test
    @Transactional
    @DisplayName("开始时间为空允许保存且不触发冲突检查")
    void nullStartTimeAllowed() throws Exception {
        mockMvc.perform(post("/surgeries/manage/save").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "TSY011")
                        .param("type", "未排时间手术")
                        .param("surgeryDate", "2026-12-02")
                        .param("startTime", "")
                        .param("cost", "100")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D001")
                        .param("admissionNo", "ZY20261201001"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries/TSY011"));

        Surgery created = surgeryService.getById("TSY011");
        assertNotNull(created);
        assertNull(created.getStartTime(), "未填写时间时应存为 NULL");
    }

    // ================= 修改 =================

    @Test
    @Transactional
    @DisplayName("修改不能更换患者")
    void editCannotChangePatient() throws Exception {
        mockMvc.perform(post("/surgeries/manage/edit").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "S20261202001")
                        .param("type", "术后调整")
                        .param("surgeryDate", "2026-12-02")
                        .param("startTime", "09:00")
                        .param("cost", "7000")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D003")
                        .param("admissionNo", "ZY20261210006"))
                .andExpect(status().is3xxRedirection());

        Surgery updated = surgeryService.getById("S20261202001");
        assertEquals("ZY20261201001", updated.getAdmissionNo(), "患者不能被更换");
        assertEquals("术后调整", updated.getType());
        assertEquals(0, new java.math.BigDecimal("7000").compareTo(updated.getCost()));
    }

    @Test
    @Transactional
    @DisplayName("编辑时排除当前记录，不误判自身冲突")
    void editExcludesSelfConflict() throws Exception {
        mockMvc.perform(post("/surgeries/manage/edit").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "S20261202001")
                        .param("type", "阑尾切除术")
                        .param("surgeryDate", "2026-12-02")
                        .param("startTime", "09:00")
                        .param("cost", "6800")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D003"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries/S20261202001"))
                .andExpect(flash().attribute("success", containsString("修改成功")));
    }

    // ================= 删除 =================

    @Test
    @Transactional
    @DisplayName("存在协助记录时删除失败并显示准确数量")
    void deleteBlockedByAssistance() throws Exception {
        mockMvc.perform(post("/surgeries/manage/delete/S20261202001").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("3 条协助记录")));

        assertNotNull(surgeryService.getById("S20261202001"), "被引用的手术不应被删除");
    }

    @Test
    @Transactional
    @DisplayName("没有协助记录的手术可以删除")
    void deleteWithoutAssistance() throws Exception {
        mockMvc.perform(post("/surgeries/manage/save").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", "TSY012")
                        .param("type", "待删除手术")
                        .param("surgeryDate", "2026-12-21")
                        .param("startTime", "11:00")
                        .param("cost", "100")
                        .param("roomNo", "OR01")
                        .param("doctorNo", "D001")
                        .param("admissionNo", "ZY20261201001"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/surgeries/manage/delete/TSY012").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/surgeries"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(surgeryService.getById("TSY012"), "无协助记录的手术应被删除");
    }

    // ================= 工具方法 =================

    private void assertCreateRejected(String surgeryNo, String date, String time, String cost,
                                      String roomNo, String doctorNo, String admissionNo, String expected) throws Exception {
        mockMvc.perform(post("/surgeries/manage/save").session(sessionOf("ADMIN", null))
                        .param("surgeryNo", surgeryNo)
                        .param("type", "校验用例")
                        .param("surgeryDate", date)
                        .param("startTime", time)
                        .param("cost", cost)
                        .param("roomNo", roomNo)
                        .param("doctorNo", doctorNo)
                        .param("admissionNo", admissionNo))
                .andExpect(status().isOk())
                .andExpect(view().name("surgery/form"))
                .andExpect(model().attribute("error", containsString(expected)));

        assertNull(surgeryService.getById(surgeryNo), "校验失败时不应写入记录");
    }

    @SuppressWarnings("unchecked")
    private List<String> surgeryNumbersFor(String role, String businessId) throws Exception {
        Object attribute = mockMvc.perform(get("/surgeries").session(sessionOf(role, businessId)))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get("surgeries");
        return ((List<Surgery>) attribute).stream().map(Surgery::getSurgeryNo).toList();
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, role.toLowerCase() + "_tester", role, businessId));
        return session;
    }
}
