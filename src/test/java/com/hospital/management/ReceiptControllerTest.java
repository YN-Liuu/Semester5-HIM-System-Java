package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Receipt;
import com.hospital.management.service.ReceiptService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 收费只读管理测试：ADMIN 权限、筛选、金额汇总、排序、详情与侧栏。
 * 本阶段全部为只读请求，不写入数据库。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReceiptControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReceiptService receiptService;

    // ================= 权限 =================

    @Test
    @DisplayName("匿名访问收费列表跳转登录页")
    void anonymousListRedirected() throws Exception {
        mockMvc.perform(get("/receipts"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 访问收费列表返回 200")
    void adminListOk() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("receipt/list"))
                .andExpect(model().attribute("receipts", hasSize(9)))
                .andExpect(model().attribute("count", 9))
                .andExpect(model().attribute("totalAmount", new BigDecimal("61940.50")))
                .andExpect(model().attribute("activeMenu", "receipts"))
                .andExpect(content().string(containsString("R20261201001")))
                .andExpect(content().string(containsString("住院预交金")))
                .andExpect(content().string(containsString("李明宇")))
                .andExpect(content().string(containsString("在院")));
    }

    @Test
    @DisplayName("ADMIN 访问收费详情返回 200")
    void adminDetailOk() throws Exception {
        mockMvc.perform(get("/receipts/R20261201001").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("receipt/detail"))
                .andExpect(model().attribute("activeMenu", "receipts"))
                .andExpect(content().string(containsString("住院预交金")))
                .andExpect(content().string(containsString("李明宇")))
                .andExpect(content().string(containsString("admin")))
                .andExpect(content().string(containsString("2026-12-01")))
                .andExpect(content().string(containsString("在院")))
                .andExpect(content().string(containsString("入院日期")))
                .andExpect(content().string(containsString("创建时间")))
                .andExpect(content().string(containsString("更新时间")))
                .andExpect(content().string(not(containsString("receipts/manage"))))
                .andExpect(content().string(not(containsString("新增收费"))))
                .andExpect(content().string(not(containsString("编辑收费"))))
                .andExpect(content().string(not(containsString("删除收费"))));
    }

    @Test
    @DisplayName("DOCTOR 访问收费列表和详情均返回 403")
    void doctorForbidden() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/receipts/R20261201001").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("NURSE 访问收费列表返回 403")
    void nurseForbidden() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("PATIENT 访问收费列表返回 403")
    void patientForbidden() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("侧栏只有 ADMIN 显示收费管理入口")
    void sidebarOnlyAdmin() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("收费管理")))
                .andExpect(content().string(containsString("href=\"/receipts\"")));

        mockMvc.perform(get("/").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("收费管理"))));

        mockMvc.perform(get("/").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("收费管理"))));

        mockMvc.perform(get("/").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("收费管理"))));
    }

    // ================= 列表筛选与汇总 =================

    @Test
    @DisplayName("默认显示 9 条收费记录并按日期、编号倒序")
    void defaultListAndSorting() throws Exception {
        MvcResult result = mockMvc.perform(get("/receipts").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(9)))
                .andReturn();

        List<Receipt> receipts = receiptsOf(result);
        assertEquals("R20261209007", receipts.get(0).getReceiptNo());
        assertEquals("R20261206009", receipts.get(1).getReceiptNo());
        assertEquals("R20261206006", receipts.get(2).getReceiptNo());
        assertEquals("R20261126008", receipts.get(8).getReceiptNo());
    }

    @Test
    @DisplayName("按住院号精确筛选")
    void filterByAdmissionNo() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("admissionNo", "ZY20261201001")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(2)))
                .andExpect(model().attribute("count", 2))
                .andExpect(model().attribute("totalAmount", new BigDecimal("11800.00")))
                .andExpect(content().string(containsString("R20261202002")));
    }

    @Test
    @DisplayName("按收款开始日期筛选，包含当天")
    void filterByStartDate() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("startDate", "2026-12-06")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(3)))
                .andExpect(model().attribute("count", 3))
                .andExpect(model().attribute("totalAmount", new BigDecimal("16480.00")))
                .andExpect(content().string(containsString("R20261206006")))
                .andExpect(content().string(containsString("R20261206009")))
                .andExpect(content().string(containsString("R20261209007")));
    }

    @Test
    @DisplayName("按收款结束日期筛选，包含当天")
    void filterByEndDate() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("endDate", "2026-12-01")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(2)))
                .andExpect(model().attribute("count", 2))
                .andExpect(model().attribute("totalAmount", new BigDecimal("20600.00")))
                .andExpect(content().string(containsString("R20261201001")))
                .andExpect(content().string(containsString("R20261126008")));
    }

    @Test
    @DisplayName("住院号与日期筛选条件 AND 生效")
    void filtersUseAnd() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("admissionNo", "ZY20261205003")
                        .param("startDate", "2026-12-06")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(1)))
                .andExpect(model().attribute("count", 1))
                .andExpect(model().attribute("totalAmount", new BigDecimal("12800.00")))
                .andExpect(content().string(containsString("R20261206006")));
    }

    @Test
    @DisplayName("开始日期晚于结束日期时提示错误并返回空结果")
    void startDateAfterEndDate() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("startDate", "2026-12-10")
                        .param("endDate", "2026-12-01")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(0)))
                .andExpect(model().attribute("count", 0))
                .andExpect(model().attribute("totalAmount", new BigDecimal("0.00")))
                .andExpect(model().attribute("error", containsString("开始日期不能晚于结束日期")))
                .andExpect(content().string(containsString("开始日期不能晚于结束日期")));
    }

    @Test
    @DisplayName("空结果显示 0 条和 0.00")
    void emptyResult() throws Exception {
        mockMvc.perform(get("/receipts")
                        .param("admissionNo", "ZY-NOT-EXIST")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("receipts", hasSize(0)))
                .andExpect(model().attribute("count", 0))
                .andExpect(model().attribute("totalAmount", new BigDecimal("0.00")))
                .andExpect(content().string(containsString("暂无符合条件的收费记录")))
                .andExpect(content().string(containsString("￥0.00")));
    }

    // ================= 详情 =================

    @Test
    @DisplayName("已出院患者收费详情正确显示")
    void dischargedPatientDetail() throws Exception {
        mockMvc.perform(get("/receipts/R20261126008").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("receipt/detail"))
                .andExpect(content().string(containsString("陈秀珍")))
                .andExpect(content().string(containsString("已出院")))
                .andExpect(content().string(containsString("2026-12-06")))
                .andExpect(content().string(containsString("手术费")));
    }

    @Test
    @DisplayName("不存在的收据编号返回列表并提示")
    void missingReceiptRedirected() throws Exception {
        mockMvc.perform(get("/receipts/R-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/receipts"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("ADMIN 列表只显示新增入口，不显示编辑、删除入口")
    void adminListHasNoManageButtons() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("receipts/manage/edit"))))
                .andExpect(content().string(not(containsString("receipts/manage/delete"))))
                .andExpect(content().string(not(containsString("编辑收费"))))
                .andExpect(content().string(not(containsString("删除收费"))));
    }

    // ================= 新增收费 =================

    @Test
    @DisplayName("ADMIN 可以打开新增收费页面")
    void adminCreatePageOk() throws Exception {
        mockMvc.perform(get("/receipts/manage/create").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("receipt/form"))
                .andExpect(model().attribute("patients", hasSize(7)))
                .andExpect(model().attribute("cashierUsername", "test-admin"))
                .andExpect(model().attribute("activeMenu", "receipts"))
                .andExpect(content().string(containsString("新增收费")))
                .andExpect(content().string(containsString("收款员取自当前登录用户")));
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 新增收费成功，cashier 取 Session 并忽略伪造参数")
    void adminCreatesReceiptWithSessionCashier() throws Exception {
        mockMvc.perform(createRequest("TR1093C001", "测试收费", "123.45",
                        "ZY20261201001", "2026-12-10")
                        .param("cashier", "forged-user")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/receipts"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        Receipt saved = receiptService.getById("TR1093C001");
        assertNotNull(saved);
        assertEquals("test-admin", saved.getCashier());
        assertEquals("测试收费", saved.getItem());
        assertEquals(new BigDecimal("123.45"), saved.getAmount());
        assertEquals("ZY20261201001", saved.getAdmissionNo());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
    }

    @Test
    @Transactional
    @DisplayName("新增成功后列表页显示成功提示")
    void createSuccessFlashRenderedOnList() throws Exception {
        MockHttpSession session = sessionOf("ADMIN", null);
        mockMvc.perform(createRequest("TR1093C014", "成功提示测试", "10.00",
                        "ZY20261201001", "2026-12-10").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/receipts"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        mockMvc.perform(get("/receipts").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("新增成功")));
    }

    @Test
    @DisplayName("重复收据编号被拒绝")
    void duplicateReceiptNoRejected() throws Exception {
        assertCreateRejected(createRequest("R20261201001", "测试收费", "10.00",
                "ZY20261201001", "2026-12-10"), "已存在");
    }

    @Test
    @DisplayName("不存在的住院号被拒绝且不产生记录")
    void missingPatientRejectedOnCreate() throws Exception {
        assertCreateRejected(createRequest("TR1093C002", "测试收费", "10.00",
                "ZY-NOT-EXIST", "2026-12-10"), "不存在");
        assertNull(receiptService.getById("TR1093C002"));
    }

    @Test
    @DisplayName("负数金额被拒绝且不产生记录")
    void negativeAmountRejectedOnCreate() throws Exception {
        assertCreateRejected(createRequest("TR1093C003", "测试收费", "-0.01",
                "ZY20261201001", "2026-12-10"), "不能小于0");
        assertNull(receiptService.getById("TR1093C003"));
    }

    @Test
    @Transactional
    @DisplayName("金额为 0 允许新增")
    void zeroAmountAllowedOnCreate() throws Exception {
        mockMvc.perform(createRequest("TR1093C004", "零金额测试", "0.00",
                        "ZY20261201001", "2026-12-10")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/receipts"));

        Receipt saved = receiptService.getById("TR1093C004");
        assertNotNull(saved);
        assertEquals(new BigDecimal("0.00"), saved.getAmount());
    }

    @Test
    @DisplayName("必填字段校验")
    void requiredFieldsValidationOnCreate() throws Exception {
        assertCreateRejected(createRequest("", "测试收费", "10.00",
                "ZY20261201001", "2026-12-10"), "收据编号不能为空");
        assertCreateRejected(createRequest("TR1093C005", "", "10.00",
                "ZY20261201001", "2026-12-10"), "收费项目不能为空");
        assertCreateRejected(createRequest("TR1093C006", "测试收费", "10.00",
                "ZY20261201001", ""), "收费日期不能为空");
        assertCreateRejected(createRequest("TR1093C011", "测试收费", "",
                "ZY20261201001", "2026-12-10"), "金额不能为空");
        assertCreateRejected(createRequest("TR1093C012", "测试收费", "abc",
                "ZY20261201001", "2026-12-10"), "金额格式不正确");
        assertCreateRejected(createRequest("TR1093C013", "测试收费", "10.00",
                "ZY20261201001", "2026/12/10"), "收费日期格式不正确");
    }

    @Test
    @DisplayName("字段长度校验")
    void lengthValidationOnCreate() throws Exception {
        assertCreateRejected(createRequest("D".repeat(21), "测试收费", "10.00",
                "ZY20261201001", "2026-12-10"), "长度不能超过 20");
        assertCreateRejected(createRequest("TR1093C007", "项".repeat(101), "10.00",
                "ZY20261201001", "2026-12-10"), "长度不能超过 100");
    }

    @Test
    @DisplayName("DOCTOR、NURSE、PATIENT 访问新增页面和提交均 403")
    void nonAdminForbiddenCreate() throws Exception {
        MockHttpSession doctor = sessionOf("DOCTOR", "D001");
        MockHttpSession nurse = sessionOf("NURSE", "N001");
        MockHttpSession patient = sessionOf("PATIENT", "ZY20261201001");

        mockMvc.perform(get("/receipts/manage/create").session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
        mockMvc.perform(createRequest("TR1093C008", "测试收费", "10.00",
                        "ZY20261201001", "2026-12-10").session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/receipts/manage/create").session(nurse))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
        mockMvc.perform(createRequest("TR1093C009", "测试收费", "10.00",
                        "ZY20261201001", "2026-12-10").session(nurse))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/receipts/manage/create").session(patient))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
        mockMvc.perform(createRequest("TR1093C010", "测试收费", "10.00",
                        "ZY20261201001", "2026-12-10").session(patient))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("匿名访问新增页面和提交跳转登录页")
    void anonymousCreateRedirected() throws Exception {
        mockMvc.perform(get("/receipts/manage/create"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(post("/receipts/manage"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("列表页 ADMIN 显示新增收费入口")
    void adminListShowsCreateEntry() throws Exception {
        mockMvc.perform(get("/receipts").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("新增收费")))
                .andExpect(content().string(containsString("href=\"/receipts/manage/create\"")));
    }

    // ================= 测试辅助 =================

    @SuppressWarnings("unchecked")
    private List<Receipt> receiptsOf(MvcResult result) {
        return (List<Receipt>) result.getModelAndView().getModel().get("receipts");
    }

    private void assertCreateRejected(MockHttpServletRequestBuilder request,
                                      String errorFragment) throws Exception {
        mockMvc.perform(request.session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("receipt/form"))
                .andExpect(model().attribute("error", containsString(errorFragment)))
                .andExpect(content().string(containsString(errorFragment)));
    }

    private MockHttpServletRequestBuilder createRequest(String receiptNo, String item, String amount,
                                                        String admissionNo, String payDate) {
        return post("/receipts/manage")
                .param("receiptNo", receiptNo)
                .param("item", item)
                .param("amount", amount)
                .param("admissionNo", admissionNo)
                .param("payDate", payDate);
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, "test-" + role.toLowerCase(), role, businessId));
        return session;
    }
}
