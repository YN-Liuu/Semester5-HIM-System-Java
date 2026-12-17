package com.hospital.management;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Prescription;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.PrescriptionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 处方药品明细管理测试：四种角色权限、数据范围、详情二次授权，
 * 以及 ADMIN 新增 / 编辑 / 单条删除与业务校验。
 * 写操作测试全部使用事务回滚，避免污染 10 条初始化处方明细。
 */
@SpringBootTest
@AutoConfigureMockMvc
class PrescriptionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PrescriptionService prescriptionService;

    @Autowired
    private PatientService patientService;

    @Autowired
    private DoctorService doctorService;

    // ================= 权限：列表与详情 =================

    @Test
    @DisplayName("匿名访问处方列表跳转登录页")
    void anonymousListRedirected() throws Exception {
        mockMvc.perform(get("/prescriptions"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 访问处方列表返回全部 10 条明细与金额合计")
    void adminListOk() throws Exception {
        mockMvc.perform(get("/prescriptions").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/list"))
                .andExpect(model().attribute("prescriptions", hasSize(10)))
                .andExpect(model().attribute("count", 10))
                .andExpect(model().attribute("totalCost", new BigDecimal("507.50")))
                .andExpect(model().attribute("canManage", true))
                .andExpect(model().attribute("activeMenu", "prescriptions"))
                .andExpect(content().string(containsString("RX20261201001")))
                .andExpect(content().string(containsString("头孢呋辛酯片")))
                .andExpect(content().string(containsString("李明宇")))
                .andExpect(content().string(containsString("王志强")))
                .andExpect(content().string(containsString("新增处方明细")));
    }

    @Test
    @DisplayName("DOCTOR 只能看到本人开具的处方明细")
    void doctorSeesOnlyOwnLines() throws Exception {
        mockMvc.perform(get("/prescriptions").session(sessionOf("DOCTOR", "D003")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(3)))
                .andExpect(model().attribute("count", 3))
                .andExpect(model().attribute("totalCost", new BigDecimal("108.50")))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(containsString("头孢呋辛酯片")))
                .andExpect(content().string(not(containsString("熊去氧胆酸胶囊"))))
                .andExpect(content().string(not(containsString("新增处方明细"))));
    }

    @Test
    @DisplayName("DOCTOR 修改 doctorNo 参数不能查看其他医生记录")
    void doctorCannotBypassScopeViaDoctorNo() throws Exception {
        mockMvc.perform(get("/prescriptions")
                        .param("doctorNo", "D001")
                        .session(sessionOf("DOCTOR", "D003")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(0)))
                .andExpect(model().attribute("error", containsString("医生只能按本人工号筛选处方记录")))
                .andExpect(content().string(not(containsString("熊去氧胆酸胶囊"))));
    }

    @Test
    @DisplayName("DOCTOR 使用本人工号筛选仍然只返回本人记录")
    void doctorFilterOwnDoctorNoAllowed() throws Exception {
        mockMvc.perform(get("/prescriptions")
                        .param("doctorNo", "D003")
                        .session(sessionOf("DOCTOR", "D003")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(3)));
    }

    @Test
    @DisplayName("处方编号、住院号筛选与角色范围 AND 组合")
    void filtersUseAnd() throws Exception {
        mockMvc.perform(get("/prescriptions")
                        .param("prescriptionNo", "RX20261201001")
                        .param("admissionNo", "ZY20261201001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(3)))
                .andExpect(model().attribute("totalCost", new BigDecimal("108.50")));

        mockMvc.perform(get("/prescriptions")
                        .param("admissionNo", "ZY20261203002")
                        .session(sessionOf("DOCTOR", "D003")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(0)));
    }

    @Test
    @DisplayName("ADMIN 访问处方详情返回 200")
    void adminDetailOk() throws Exception {
        mockMvc.perform(get("/prescriptions/2").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/detail"))
                .andExpect(model().attribute("canManage", true))
                .andExpect(model().attribute("activeMenu", "prescriptions"))
                .andExpect(content().string(containsString("头孢呋辛酯片")))
                .andExpect(content().string(containsString("0.25g×12片/盒")))
                .andExpect(content().string(containsString("李明宇")))
                .andExpect(content().string(containsString("王志强")))
                .andExpect(content().string(containsString("开方时间")))
                .andExpect(content().string(containsString("更新时间")))
                .andExpect(content().string(containsString("编辑明细")))
                .andExpect(content().string(containsString("删除该条明细")));
    }

    @Test
    @DisplayName("DOCTOR 可查看本人明细详情且不显示写操作入口")
    void doctorOwnDetailOk() throws Exception {
        mockMvc.perform(get("/prescriptions/7").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/detail"))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(containsString("熊去氧胆酸胶囊")))
                .andExpect(content().string(not(containsString("编辑明细"))))
                .andExpect(content().string(not(containsString("删除该条明细"))));
    }

    @Test
    @DisplayName("DOCTOR 访问其他医生明细详情被拒绝")
    void doctorOtherDetailDenied() throws Exception {
        mockMvc.perform(get("/prescriptions/7").session(sessionOf("DOCTOR", "D002")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions"))
                .andExpect(flash().attribute("error", containsString("无权查看处方明细")));
    }

    @Test
    @DisplayName("不存在的明细 ID 返回列表并提示")
    void missingDetailRedirected() throws Exception {
        mockMvc.perform(get("/prescriptions/999999").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions"))
                .andExpect(flash().attribute("error", containsString("不存在或已被删除")));
    }

    // ================= 权限：管理路由 =================

    @Test
    @DisplayName("NURSE 访问全部处方路由均 403")
    void nurseForbiddenEverywhere() throws Exception {
        MockHttpSession nurse = sessionOf("NURSE", "N001");
        assertForbidden(get("/prescriptions"), nurse);
        assertForbidden(get("/prescriptions/2"), nurse);
        assertForbidden(get("/prescriptions/manage/create"), nurse);
        assertForbidden(createRequest("TRX10102N01", "测试药品", "", "1", "1.00",
                "ZY20261201001", "D001"), nurse);
        assertForbidden(get("/prescriptions/manage/2/edit"), nurse);
        assertForbidden(updateRequest(2L, "测试药品", "", "1", "1.00"), nurse);
        assertForbidden(deleteRequest(2L), nurse);
    }

    @Test
    @DisplayName("PATIENT 访问全部处方路由均 403")
    void patientForbiddenEverywhere() throws Exception {
        MockHttpSession patient = sessionOf("PATIENT", "ZY20261201001");
        assertForbidden(get("/prescriptions"), patient);
        assertForbidden(get("/prescriptions/2"), patient);
        assertForbidden(get("/prescriptions/manage/create"), patient);
        assertForbidden(createRequest("TRX10102P01", "测试药品", "", "1", "1.00",
                "ZY20261201001", "D001"), patient);
        assertForbidden(get("/prescriptions/manage/2/edit"), patient);
        assertForbidden(updateRequest(2L, "测试药品", "", "1", "1.00"), patient);
        assertForbidden(deleteRequest(2L), patient);
    }

    @Test
    @DisplayName("DOCTOR 访问处方管理 GET/POST 路由均 403")
    void doctorForbiddenManageRoutes() throws Exception {
        MockHttpSession doctor = sessionOf("DOCTOR", "D003");
        assertForbidden(get("/prescriptions/manage/create"), doctor);
        assertForbidden(createRequest("TRX10102D01", "测试药品", "", "1", "1.00",
                "ZY20261201001", "D003"), doctor);
        assertForbidden(get("/prescriptions/manage/2/edit"), doctor);
        assertForbidden(updateRequest(2L, "测试药品", "", "1", "1.00"), doctor);
        assertForbidden(deleteRequest(2L), doctor);
    }

    @Test
    @DisplayName("匿名访问处方详情与管理路由跳转登录页")
    void anonymousManageRedirected() throws Exception {
        assertAnonymousRedirected(get("/prescriptions/2"));
        assertAnonymousRedirected(get("/prescriptions/manage/create"));
        assertAnonymousRedirected(createRequest("TRX10102X01", "测试药品", "", "1", "1.00",
                "ZY20261201001", "D001"));
        assertAnonymousRedirected(deleteRequest(2L));
    }

    @Test
    @DisplayName("GET 请求不能触发处方明细删除")
    void getDeleteNotAllowed() throws Exception {
        mockMvc.perform(get("/prescriptions/manage/3/delete").session(sessionOf("ADMIN", null)))
                .andExpect(status().isMethodNotAllowed());
        assertNotNull(prescriptionService.getById(3L));
    }

    @Test
    @DisplayName("侧栏仅 ADMIN 与 DOCTOR 显示处方管理入口")
    void sidebarVisibility() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("处方管理")))
                .andExpect(content().string(containsString("href=\"/prescriptions\"")));

        mockMvc.perform(get("/").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/prescriptions\"")));

        mockMvc.perform(get("/").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("处方管理"))));

        mockMvc.perform(get("/").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("处方管理"))));
    }

    // ================= 新增 =================

    @Test
    @DisplayName("ADMIN 可以打开新增处方明细页面")
    void adminCreatePageOk() throws Exception {
        mockMvc.perform(get("/prescriptions/manage/create").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/form"))
                .andExpect(model().attribute("patients", hasSize(7)))
                .andExpect(model().attribute("doctors", hasSize(6)))
                .andExpect(model().attribute("prescriptionMode", "create"))
                .andExpect(model().attribute("activeMenu", "prescriptions"))
                .andExpect(content().string(containsString("新增处方明细")))
                .andExpect(content().string(containsString("同一编号可继续新增其他药品明细")));
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 新增处方明细成功并跳转详情")
    void adminCreatesLine() throws Exception {
        mockMvc.perform(createRequest("TRX10102A01", "测试药品A", "10mg/片", "2", "12.34",
                        "ZY20261201001", "D001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/prescriptions/*"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        Prescription saved = singleLineOf("TRX10102A01");
        assertNotNull(saved);
        assertEquals("测试药品A", saved.getDrugName());
        assertEquals("10mg/片", saved.getSpec());
        assertEquals(2, saved.getQuantity());
        assertEquals(new BigDecimal("12.34"), saved.getCost());
        assertEquals("ZY20261201001", saved.getAdmissionNo());
        assertEquals("D001", saved.getDoctorNo());
        // created_at / updated_at 由数据库维护
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
    }

    @Test
    @Transactional
    @DisplayName("同一处方编号新增不同药品成功")
    void samePrescriptionDifferentDrugAllowed() throws Exception {
        mockMvc.perform(createRequest("RX20261201001", "阿莫西林胶囊", "0.5g×24粒/盒", "1", "20.00",
                        "ZY20261201001", "D003")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("新增成功")));

        assertEquals(4, countOfPrescriptionNo("RX20261201001"));
    }

    @Test
    @DisplayName("同一处方下相同药品与规格被拒绝")
    void duplicateDrugAndSpecRejected() throws Exception {
        assertCreateRejected(createRequest("RX20261201001", "头孢呋辛酯片", "0.25g×12片/盒", "1", "10.00",
                "ZY20261201001", "D003"), "已存在药品");
        assertEquals(3, countOfPrescriptionNo("RX20261201001"));
    }

    @Test
    @Transactional
    @DisplayName("同一药品不同规格允许新增")
    void sameDrugDifferentSpecAllowed() throws Exception {
        mockMvc.perform(createRequest("RX20261201001", "头孢呋辛酯片", "0.5g×6片/盒", "1", "30.00",
                        "ZY20261201001", "D003")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("新增成功")));

        assertEquals(4, countOfPrescriptionNo("RX20261201001"));
    }

    @Test
    @DisplayName("不存在的患者住院号被拒绝且不留数据")
    void missingPatientRejected() throws Exception {
        assertCreateRejected(createRequest("TRX10102B01", "测试药品", "", "1", "10.00",
                "ZY-NOT-EXIST", "D001"), "不存在");
        assertEquals(0, countOfPrescriptionNo("TRX10102B01"));
    }

    @Test
    @DisplayName("不存在的医生工号被拒绝且不留数据")
    void missingDoctorRejected() throws Exception {
        assertCreateRejected(createRequest("TRX10102B02", "测试药品", "", "1", "10.00",
                "ZY20261201001", "D999"), "不存在");
        assertEquals(0, countOfPrescriptionNo("TRX10102B02"));
    }

    @Test
    @DisplayName("必填字段、数量与金额格式校验")
    void fieldFormatValidationOnCreate() throws Exception {
        assertCreateRejected(createRequest("", "测试药品", "", "1", "10.00",
                "ZY20261201001", "D001"), "处方编号不能为空");
        assertCreateRejected(createRequest("TRX10102C01", "", "", "1", "10.00",
                "ZY20261201001", "D001"), "药品名称不能为空");
        assertCreateRejected(createRequest("TRX10102C02", "测试药品", "", "",
                "10.00", "ZY20261201001", "D001"), "数量不能为空");
        assertCreateRejected(createRequest("TRX10102C03", "测试药品", "", "1",
                "", "ZY20261201001", "D001"), "金额不能为空");
        assertCreateRejected(createRequest("TRX10102C04", "测试药品", "", "1",
                "abc", "ZY20261201001", "D001"), "金额格式不正确");
        assertCreateRejected(createRequest("TRX10102C05", "测试药品", "", "1", "10.00",
                "ZY20261201001", ""), "医生工号不能为空");
    }

    @Test
    @DisplayName("数量必须为正整数")
    void quantityValidation() throws Exception {
        assertCreateRejected(createRequest("TRX10102Q01", "测试药品", "", "0", "10.00",
                "ZY20261201001", "D001"), "数量必须为正整数");
        assertCreateRejected(createRequest("TRX10102Q02", "测试药品", "", "-1", "10.00",
                "ZY20261201001", "D001"), "数量必须为正整数");
        assertCreateRejected(createRequest("TRX10102Q03", "测试药品", "", "1.5", "10.00",
                "ZY20261201001", "D001"), "数量必须为正整数");
        assertCreateRejected(createRequest("TRX10102Q04", "测试药品", "", "abc", "10.00",
                "ZY20261201001", "D001"), "数量必须为正整数");
        assertEquals(0, countOfPrescriptionNo("TRX10102Q01"));
    }

    @Test
    @DisplayName("金额负数、超两位小数、超范围被拒绝，0 允许")
    void costValidation() throws Exception {
        assertCreateRejected(createRequest("TRX10102M01", "测试药品", "", "1", "-0.01",
                "ZY20261201001", "D001"), "金额不能小于0");
        assertCreateRejected(createRequest("TRX10102M02", "测试药品", "", "1", "10.123",
                "ZY20261201001", "D001"), "金额最多保留两位小数");
        assertCreateRejected(createRequest("TRX10102M03", "测试药品", "", "1", "100000000.00",
                "ZY20261201001", "D001"), "金额不能超过");
        assertEquals(0, countOfPrescriptionNo("TRX10102M01"));
    }

    @Test
    @Transactional
    @DisplayName("金额 0 允许新增")
    void zeroCostAllowed() throws Exception {
        mockMvc.perform(createRequest("TRX10102M04", "零金额药品", "", "1", "0.00",
                        "ZY20261201001", "D001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection());

        Prescription saved = singleLineOf("TRX10102M04");
        assertNotNull(saved);
        assertEquals(new BigDecimal("0.00"), saved.getCost());
    }

    @Test
    @Transactional
    @DisplayName("规格提交空值按空字符串保存")
    void emptySpecAllowed() throws Exception {
        mockMvc.perform(createRequest("TRX10102S01", "无规格药品", "", "1", "8.00",
                        "ZY20261201001", "D001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection());

        Prescription saved = singleLineOf("TRX10102S01");
        assertNotNull(saved);
        assertEquals("", saved.getSpec());
    }

    @Test
    @DisplayName("字段长度校验")
    void lengthValidation() throws Exception {
        assertCreateRejected(createRequest("R".repeat(21), "测试药品", "", "1", "10.00",
                "ZY20261201001", "D001"), "长度不能超过 20");
        assertCreateRejected(createRequest("TRX10102L01", "药".repeat(101), "", "1", "10.00",
                "ZY20261201001", "D001"), "长度不能超过 100");
        assertCreateRejected(createRequest("TRX10102L02", "测试药品", "规".repeat(101), "1", "10.00",
                "ZY20261201001", "D001"), "长度不能超过 100");
    }

    @Test
    @Transactional
    @DisplayName("新增成功后列表与详情显示正确")
    void createdLineVisibleInListAndDetail() throws Exception {
        mockMvc.perform(createRequest("TRX10102V01", "可见性药品", "5ml/支", "3", "18.80",
                        "ZY20261201001", "D001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection());

        Prescription saved = singleLineOf("TRX10102V01");
        assertNotNull(saved);

        mockMvc.perform(get("/prescriptions")
                        .param("prescriptionNo", "TRX10102V01")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("prescriptions", hasSize(1)))
                .andExpect(content().string(containsString("可见性药品")))
                .andExpect(content().string(containsString("5ml/支")));

        mockMvc.perform(get("/prescriptions/" + saved.getId()).session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("可见性药品")))
                .andExpect(content().string(containsString("18.80")));
    }

    // ================= 编辑 =================

    @Test
    @DisplayName("ADMIN 可以打开编辑页面，锁定字段只读")
    void adminEditPageOk() throws Exception {
        mockMvc.perform(get("/prescriptions/manage/3/edit").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/form"))
                .andExpect(model().attribute("prescriptionMode", "edit"))
                .andExpect(content().string(containsString("布洛芬缓释胶囊")))
                .andExpect(content().string(containsString("处方编号不可修改")))
                .andExpect(content().string(containsString("医生关联不可修改")));
    }

    @Test
    @DisplayName("编辑不存在的明细返回列表并提示")
    void editMissingLineRedirected() throws Exception {
        mockMvc.perform(get("/prescriptions/manage/999999/edit").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions"))
                .andExpect(flash().attribute("error", containsString("不存在或已被删除")));
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 编辑药品名称、规格、数量、金额成功")
    void adminEditsLine() throws Exception {
        mockMvc.perform(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×20粒/盒", "5", "99.99")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions/3"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Prescription updated = prescriptionService.getById(3L);
        assertNotNull(updated);
        assertEquals(5, updated.getQuantity());
        assertEquals(new BigDecimal("99.99"), updated.getCost());
        assertEquals("布洛芬缓释胶囊", updated.getDrugName());
    }

    @Test
    @Transactional
    @DisplayName("编辑时伪造锁定字段不会修改原记录")
    void editIgnoresForgedLockedFields() throws Exception {
        mockMvc.perform(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×20粒/盒", "2", "28.50")
                        .param("prescriptionNo", "HACKED0001")
                        .param("admissionNo", "ZY20261120001")
                        .param("doctorNo", "D001")
                        .param("createdAt", "2000-01-01T00:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions/3"));

        Prescription updated = prescriptionService.getById(3L);
        assertNotNull(updated);
        assertEquals("RX20261201001", updated.getPrescriptionNo());
        assertEquals("ZY20261201001", updated.getAdmissionNo());
        assertEquals("D003", updated.getDoctorNo());
        assertEquals(2, updated.getQuantity());
    }

    @Test
    @DisplayName("编辑产生唯一键冲突被拒绝")
    void editDuplicateRejected() throws Exception {
        mockMvc.perform(updateRequest(3L, "头孢呋辛酯片", "0.25g×12片/盒", "1", "10.00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/form"))
                .andExpect(model().attribute("error", containsString("已存在药品")));

        Prescription unchanged = prescriptionService.getById(3L);
        assertNotNull(unchanged);
        assertEquals("布洛芬缓释胶囊", unchanged.getDrugName());
    }

    @Test
    @DisplayName("编辑时的数量与金额校验")
    void editValidation() throws Exception {
        assertEditRejected(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×20粒/盒", "0", "10.00"),
                "数量必须为正整数");
        assertEditRejected(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×20粒/盒", "1", "-1.00"),
                "金额不能小于0");
        assertEditRejected(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×20粒/盒", "1", "1.234"),
                "金额最多保留两位小数");
    }

    @Test
    @Transactional
    @DisplayName("编辑成功后详情显示更新值")
    void editedLineVisibleInDetail() throws Exception {
        mockMvc.perform(updateRequest(3L, "布洛芬缓释胶囊", "0.3g×24粒/盒", "4", "41.20")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/prescriptions/3").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("0.3g×24粒/盒")))
                .andExpect(content().string(containsString("41.20")));
    }

    // ================= 单条删除 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 删除单条明细，不影响同处方其他明细")
    void adminDeletesSingleLine() throws Exception {
        mockMvc.perform(deleteRequest(3L).session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(prescriptionService.getById(3L));
        assertNotNull(prescriptionService.getById(2L));
        assertNotNull(prescriptionService.getById(4L));
        assertEquals(2, countOfPrescriptionNo("RX20261201001"));
    }

    @Test
    @DisplayName("删除不存在的明细给出明确提示")
    void deleteMissingLineRejected() throws Exception {
        mockMvc.perform(deleteRequest(999999L).session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/prescriptions"))
                .andExpect(flash().attribute("error", containsString("不存在或已被删除")));
    }

    @Test
    @Transactional
    @DisplayName("删除处方明细不影响患者与医生数据")
    void deleteDoesNotAffectPatientOrDoctor() throws Exception {
        long patientBefore = patientService.count();
        long doctorBefore = doctorService.count();

        mockMvc.perform(deleteRequest(10L).session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection());

        assertNull(prescriptionService.getById(10L));
        assertEquals(patientBefore, patientService.count());
        assertEquals(doctorBefore, doctorService.count());
        assertNotNull(patientService.getById("ZY20261210006"));
        assertNotNull(doctorService.getById("D005"));
    }

    @Test
    @DisplayName("ADMIN 列表与详情显示删除确认")
    void adminSeesDeleteConfirmation() throws Exception {
        mockMvc.perform(get("/prescriptions").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("prescription-delete-form")))
                .andExpect(content().string(containsString("确认删除处方明细")));

        mockMvc.perform(get("/prescriptions/2").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("prescription-delete-form")))
                .andExpect(content().string(containsString("确认删除处方明细")));
    }

    @Test
    @DisplayName("DOCTOR 列表不显示编辑与删除入口")
    void doctorListHidesManageEntries() throws Exception {
        mockMvc.perform(get("/prescriptions").session(sessionOf("DOCTOR", "D003")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("prescription-delete-form"))))
                .andExpect(content().string(not(containsString("/prescriptions/manage/"))));
    }

    // ================= 测试辅助 =================

    private void assertForbidden(MockHttpServletRequestBuilder request, MockHttpSession session)
            throws Exception {
        mockMvc.perform(request.session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    private void assertAnonymousRedirected(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    private void assertCreateRejected(MockHttpServletRequestBuilder request, String errorFragment)
            throws Exception {
        mockMvc.perform(request.session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/form"))
                .andExpect(model().attribute("error", containsString(errorFragment)))
                .andExpect(content().string(containsString(errorFragment)));
    }

    private void assertEditRejected(MockHttpServletRequestBuilder request, String errorFragment)
            throws Exception {
        mockMvc.perform(request.session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("prescription/form"))
                .andExpect(model().attribute("error", containsString(errorFragment)));
    }

    private MockHttpServletRequestBuilder createRequest(String prescriptionNo, String drugName,
                                                        String spec, String quantity, String cost,
                                                        String admissionNo, String doctorNo) {
        return post("/prescriptions/manage")
                .param("prescriptionNo", prescriptionNo)
                .param("drugName", drugName)
                .param("spec", spec)
                .param("quantity", quantity)
                .param("cost", cost)
                .param("admissionNo", admissionNo)
                .param("doctorNo", doctorNo);
    }

    private MockHttpServletRequestBuilder updateRequest(Long id, String drugName, String spec,
                                                        String quantity, String cost) {
        return post("/prescriptions/manage/" + id)
                .param("drugName", drugName)
                .param("spec", spec)
                .param("quantity", quantity)
                .param("cost", cost);
    }

    private MockHttpServletRequestBuilder deleteRequest(Long id) {
        return post("/prescriptions/manage/" + id + "/delete");
    }

    private Prescription singleLineOf(String prescriptionNo) {
        List<Prescription> lines = prescriptionService.list(Wrappers.<Prescription>lambdaQuery()
                .eq(Prescription::getPrescriptionNo, prescriptionNo));
        return lines.size() == 1 ? lines.get(0) : null;
    }

    private long countOfPrescriptionNo(String prescriptionNo) {
        return prescriptionService.count(Wrappers.<Prescription>lambdaQuery()
                .eq(Prescription::getPrescriptionNo, prescriptionNo));
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, "test-" + role.toLowerCase(), role, businessId));
        return session;
    }
}
