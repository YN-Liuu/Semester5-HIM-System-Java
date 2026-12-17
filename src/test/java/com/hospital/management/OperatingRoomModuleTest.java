package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.OperatingRoom;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.OperatingRoomService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 手术室管理模块：角色授权与 CRUD 行为验证。
 * 写操作测试在事务中执行并自动回滚，不污染初始化数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
class OperatingRoomModuleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatingRoomService operatingRoomService;

    @Autowired
    private NurseService nurseService;

    // ================= 角色授权 =================

    @Test
    @DisplayName("ADMIN 可访问手术室列表与管理页")
    void adminCanAccessListAndManage() throws Exception {
        mockMvc.perform(get("/operating-rooms").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("operating-room/list"));

        mockMvc.perform(get("/operating-rooms/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("operating-room/form"));
    }

    @Test
    @DisplayName("DOCTOR 可访问只读列表")
    void doctorCanReadList() throws Exception {
        mockMvc.perform(get("/operating-rooms").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(view().name("operating-room/list"));
    }

    @Test
    @DisplayName("NURSE 可访问只读列表")
    void nurseCanReadList() throws Exception {
        mockMvc.perform(get("/operating-rooms").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(view().name("operating-room/list"));
    }

    @Test
    @DisplayName("PATIENT 访问列表返回 403")
    void patientCannotReadList() throws Exception {
        mockMvc.perform(get("/operating-rooms").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("DOCTOR 访问新增/编辑/删除均返回 403")
    void doctorCannotManage() throws Exception {
        assertManageForbidden("DOCTOR", "D001");
    }

    @Test
    @DisplayName("NURSE 访问新增/编辑/删除均返回 403")
    void nurseCannotManage() throws Exception {
        assertManageForbidden("NURSE", "N001");
    }

    @Test
    @DisplayName("未登录访问手术室列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/operating-rooms"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    // ================= CRUD =================

    @Test
    @Transactional
    @DisplayName("ADMIN 新增手术室成功")
    void adminCanCreate() throws Exception {
        mockMvc.perform(post("/operating-rooms/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "TOR001")
                        .param("type", "测试手术室"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        OperatingRoom saved = operatingRoomService.getById("TOR001");
        assertNotNull(saved, "新增的手术室应已写入数据库");
        assertEquals("测试手术室", saved.getType());
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 新增时类型可留空")
    void adminCanCreateWithoutType() throws Exception {
        mockMvc.perform(post("/operating-rooms/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "TOR002")
                        .param("type", ""))
                .andExpect(redirectedUrl("/operating-rooms"));

        assertNotNull(operatingRoomService.getById("TOR002"));
        assertNull(operatingRoomService.getById("TOR002").getType(), "空类型应存为 NULL");
    }

    @Test
    @Transactional
    @DisplayName("重复编号给出友好提示，不暴露 SQL 异常")
    void duplicateRoomNoShowsFriendlyMessage() throws Exception {
        OperatingRoom existing = new OperatingRoom();
        existing.setRoomNo("TOR003");
        existing.setType("已存在");
        operatingRoomService.save(existing);

        mockMvc.perform(post("/operating-rooms/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "TOR003")
                        .param("type", "重复"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/operating-rooms/manage/new"))
                .andExpect(flash().attribute("error", containsString("已存在")));

        assertEquals("已存在", operatingRoomService.getById("TOR003").getType(), "原记录不应被覆盖");
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 编辑类型成功，且可清空类型")
    void adminCanUpdateType() throws Exception {
        OperatingRoom room = new OperatingRoom();
        room.setRoomNo("TOR004");
        room.setType("旧类型");
        operatingRoomService.save(room);

        mockMvc.perform(post("/operating-rooms/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "TOR004")
                        .param("type", "新类型"))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("success", containsString("修改成功")));
        assertEquals("新类型", operatingRoomService.getById("TOR004").getType());

        mockMvc.perform(post("/operating-rooms/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "TOR004")
                        .param("type", ""))
                .andExpect(redirectedUrl("/operating-rooms"));
        assertNull(operatingRoomService.getById("TOR004").getType(), "清空类型应写入 NULL");
    }

    @Test
    @Transactional
    @DisplayName("ADMIN 删除手术室成功")
    void adminCanDelete() throws Exception {
        OperatingRoom room = new OperatingRoom();
        room.setRoomNo("TOR005");
        operatingRoomService.save(room);

        mockMvc.perform(post("/operating-rooms/manage/delete/TOR005")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(operatingRoomService.getById("TOR005"), "删除后应查不到记录");
    }

    @Test
    @Transactional
    @DisplayName("编辑不存在的手术室给出友好提示")
    void editMissingRoomShowsMessage() throws Exception {
        mockMvc.perform(get("/operating-rooms/manage/edit/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @Transactional
    @DisplayName("更新/删除不存在的手术室给出友好提示")
    void updateAndDeleteMissingRoomShowMessage() throws Exception {
        mockMvc.perform(post("/operating-rooms/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("roomNo", "NOT-EXIST")
                        .param("type", "任意"))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("error", containsString("不存在")));

        mockMvc.perform(post("/operating-rooms/manage/delete/NOT-EXIST")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @Transactional
    @DisplayName("被护士外键引用的手术室无法删除并给出友好提示")
    void deleteReferencedRoomShowsFriendlyMessage() throws Exception {
        OperatingRoom room = new OperatingRoom();
        room.setRoomNo("TOR006");
        room.setType("被引用");
        operatingRoomService.save(room);

        Nurse nurse = new Nurse();
        nurse.setNurseNo("TNFK001");
        nurse.setName("测试护士");
        nurse.setTitle("护师");
        nurse.setRoomNo("TOR006");
        assertTrue(nurseService.save(nurse), "测试护士应创建成功");

        mockMvc.perform(post("/operating-rooms/manage/delete/TOR006")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/operating-rooms"))
                .andExpect(flash().attribute("error", containsString("正在被护士记录使用")));

        assertNotNull(operatingRoomService.getById("TOR006"), "外键引用存在时不应删除成功");
    }

    // ================= 工具方法 =================

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/operating-rooms/manage/new").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/operating-rooms/manage/edit/R001").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/operating-rooms/manage/save").session(session)
                        .param("roomNo", "HACK001").param("type", "越权"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/operating-rooms/manage/delete/R001").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, role.toLowerCase() + "_tester", role, businessId));
        return session;
    }
}
