package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.util.SessionUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * SessionUtils 身份读取与角色校验测试。
 * 不依赖 Spring 容器，直接使用 Mock 请求。
 */
class SessionUtilsTest {

    @Test
    @DisplayName("无 Session 时 getLoginUser 返回 null，不产生伪身份")
    void getLoginUserReturnsNullWithoutSession() {
        assertNull(SessionUtils.getLoginUser(new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("已登录时返回 Session 中的 LoginUser")
    void getLoginUserReturnsSessionUser() {
        MockHttpServletRequest request = requestWith(new LoginUser(1L, "admin", "ADMIN", null));
        LoginUser loginUser = SessionUtils.getLoginUser(request);
        assertEquals("admin", loginUser.getUsername());
        assertEquals("ADMIN", loginUser.getRole());
    }

    @Test
    @DisplayName("未登录调用 requireLoginUser 抛出 401")
    void requireLoginUserThrowsUnauthorized() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> SessionUtils.requireLoginUser(new MockHttpServletRequest()));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    @DisplayName("DOCTOR 调用 requireDoctorId 返回医生工号")
    void requireDoctorIdReturnsDoctorNo() {
        MockHttpServletRequest request = requestWith(new LoginUser(2L, "doctor001", "DOCTOR", "D001"));
        assertEquals("D001", SessionUtils.requireDoctorId(request));
    }

    @Test
    @DisplayName("非 DOCTOR 调用 requireDoctorId 被拒绝")
    void requireDoctorIdRejectedForOtherRoles() {
        for (String role : new String[]{"ADMIN", "NURSE", "PATIENT"}) {
            MockHttpServletRequest request = requestWith(new LoginUser(3L, "u", role, "X001"));
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> SessionUtils.requireDoctorId(request));
            assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        }
    }

    @Test
    @DisplayName("NURSE 调用 requireNurseId 返回护士工号，其他角色被拒绝")
    void requireNurseIdChecksRole() {
        MockHttpServletRequest nurse = requestWith(new LoginUser(4L, "nurse001", "NURSE", "N001"));
        assertEquals("N001", SessionUtils.requireNurseId(nurse));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> SessionUtils.requireNurseId(requestWith(new LoginUser(5L, "u", "DOCTOR", "D001"))));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    @DisplayName("PATIENT 调用 requireAdmissionNo 返回住院号，其他角色被拒绝")
    void requireAdmissionNoChecksRole() {
        MockHttpServletRequest patient = requestWith(
                new LoginUser(6L, "patient001", "PATIENT", "ZY20261201001"));
        assertEquals("ZY20261201001", SessionUtils.requireAdmissionNo(patient));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> SessionUtils.requireAdmissionNo(requestWith(new LoginUser(7L, "u", "ADMIN", null))));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    @DisplayName("业务编号为空时明确报错，而不是返回空字符串")
    void blankBusinessIdIsRejected() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> SessionUtils.requireDoctorId(requestWith(new LoginUser(8L, "doctor", "DOCTOR", ""))));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    @DisplayName("请求参数中的业务编号无法覆盖 Session 身份")
    void requestParameterCannotOverrideIdentity() {
        MockHttpServletRequest request = requestWith(
                new LoginUser(9L, "patient001", "PATIENT", "ZY20261201001"));
        request.addParameter("admissionNo", "ZY20261203002");
        request.addParameter("businessId", "ZY20261203002");

        assertEquals("ZY20261201001", SessionUtils.requireAdmissionNo(request));
    }

    private MockHttpServletRequest requestWith(LoginUser loginUser) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, loginUser);
        request.setSession(session);
        return request;
    }
}
