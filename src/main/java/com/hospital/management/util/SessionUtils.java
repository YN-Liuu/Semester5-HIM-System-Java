package com.hospital.management.util;

import com.hospital.management.dto.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 当前登录用户工具类。
 * 所有业务身份一律取自 Session，不接受请求参数传入的身份信息。
 */
public final class SessionUtils {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_DOCTOR = "DOCTOR";
    public static final String ROLE_NURSE = "NURSE";
    public static final String ROLE_PATIENT = "PATIENT";

    private SessionUtils() {
    }

    /**
     * 获取当前登录用户，未登录返回 null。
     */
    public static LoginUser getLoginUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(LoginUser.SESSION_KEY);
        return value instanceof LoginUser loginUser ? loginUser : null;
    }

    /**
     * 获取当前登录用户，未登录直接抛出 401。
     */
    public static LoginUser requireLoginUser(HttpServletRequest request) {
        LoginUser loginUser = getLoginUser(request);
        if (loginUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "未登录或会话已失效");
        }
        return loginUser;
    }

    /**
     * 要求当前用户为指定角色，角色不符抛出 403。
     */
    public static LoginUser requireRole(HttpServletRequest request, String role) {
        LoginUser loginUser = requireLoginUser(request);
        if (!role.equals(loginUser.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色无权执行该操作");
        }
        return loginUser;
    }

    /**
     * 获取当前医生工号，仅 DOCTOR 角色可调用。
     */
    public static String requireDoctorId(HttpServletRequest request) {
        return requireBusinessId(requireRole(request, ROLE_DOCTOR), "医生");
    }

    /**
     * 获取当前护士工号，仅 NURSE 角色可调用。
     */
    public static String requireNurseId(HttpServletRequest request) {
        return requireBusinessId(requireRole(request, ROLE_NURSE), "护士");
    }

    /**
     * 获取当前住院号，仅 PATIENT 角色可调用。
     */
    public static String requireAdmissionNo(HttpServletRequest request) {
        return requireBusinessId(requireRole(request, ROLE_PATIENT), "病人");
    }

    private static String requireBusinessId(LoginUser loginUser, String roleLabel) {
        String businessId = loginUser.getBusinessId();
        if (businessId == null || businessId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "当前" + roleLabel + "账号未关联业务编号");
        }
        return businessId;
    }
}
