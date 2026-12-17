package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.SysUser;
import com.hospital.management.mapper.DoctorMapper;
import com.hospital.management.mapper.NurseMapper;
import com.hospital.management.mapper.PatientMapper;
import com.hospital.management.mapper.SysUserMapper;
import com.hospital.management.service.SysUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 系统用户服务实现（sys_user）。
 */
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    private static final Logger log = LoggerFactory.getLogger(SysUserServiceImpl.class);

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_DOCTOR = "DOCTOR";
    private static final String ROLE_NURSE = "NURSE";
    private static final String ROLE_PATIENT = "PATIENT";

    /** 待审核状态：自助注册后的初始状态，不能登录 */
    private static final int STATUS_PENDING = 0;

    /** 启用状态 */
    private static final int STATUS_ENABLED = 1;

    /** 可自助注册、需审核的角色集合 */
    private static final Set<String> REVIEWABLE_ROLES = Set.of(ROLE_DOCTOR, ROLE_NURSE, ROLE_PATIENT);

    /** 用户名规则：3-20 位字母、数字或下划线 */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,20}$");

    /** 密码规则：6-32 位，至少包含一个字母和一个数字 */
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{6,32}$");

    private final PasswordEncoder passwordEncoder;

    /**
     * 注册时只做业务记录存在性校验，直接使用 Mapper。
     * 若注入 DoctorService/PatientService 会与 PatientServiceImpl 依赖本服务形成循环依赖。
     */
    private final DoctorMapper doctorMapper;

    private final NurseMapper nurseMapper;

    private final PatientMapper patientMapper;

    public SysUserServiceImpl(PasswordEncoder passwordEncoder,
                              DoctorMapper doctorMapper,
                              NurseMapper nurseMapper,
                              PatientMapper patientMapper) {
        this.passwordEncoder = passwordEncoder;
        this.doctorMapper = doctorMapper;
        this.nurseMapper = nurseMapper;
        this.patientMapper = patientMapper;
    }

    @Override
    public AuthResult authenticate(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isEmpty()) {
            return AuthResult.invalidCredentials();
        }

        // 只以用户名作为 SQL 条件，明文密码与哈希均不进入 SQL，也不会被日志打印
        SysUser user = lambdaQuery()
                .eq(SysUser::getUsername, username.trim())
                .one();

        if (user == null || user.getPassword() == null
                || !passwordEncoder.matches(rawPassword, user.getPassword())) {
            return AuthResult.invalidCredentials();
        }

        // 凭据正确后再判断停用状态，避免未通过密码校验就泄露账号状态
        if (user.getStatus() == null || user.getStatus() != STATUS_ENABLED) {
            return AuthResult.disabled();
        }

        String role = user.getRole();
        if (role == null) {
            return AuthResult.invalidCredentials();
        }

        String businessId = switch (role) {
            case ROLE_ADMIN -> null;
            case ROLE_DOCTOR -> user.getDoctorNo();
            case ROLE_NURSE -> user.getNurseNo();
            case ROLE_PATIENT -> user.getAdmissionNo();
            // 数据库 CHECK 已限制角色取值，此处对异常数据做防御
            default -> null;
        };

        boolean knownRole = ROLE_ADMIN.equals(role) || ROLE_DOCTOR.equals(role)
                || ROLE_NURSE.equals(role) || ROLE_PATIENT.equals(role);
        boolean businessMissing = businessId == null || businessId.isBlank();

        // 医生/护士/病人必须关联业务记录，避免构建不完整的登录会话
        if (!knownRole || (!ROLE_ADMIN.equals(role) && businessMissing)) {
            return AuthResult.invalidCredentials();
        }

        return AuthResult.success(new LoginUser(user.getId(), user.getUsername(), role, businessId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RegisterResult register(String username, String rawPassword, String confirmPassword,
                                   String role, String businessId) {
        String name = username == null ? "" : username.trim();
        String rawPwd = rawPassword == null ? "" : rawPassword;
        String confirmPwd = confirmPassword == null ? "" : confirmPassword;
        String targetRole = role == null ? "" : role.trim().toUpperCase();
        String business = businessId == null ? "" : businessId.trim();

        if (!USERNAME_PATTERN.matcher(name).matches()) {
            return RegisterResult.fail("用户名需为 3-20 位字母、数字或下划线");
        }
        if (!PASSWORD_PATTERN.matcher(rawPwd).matches()) {
            return RegisterResult.fail("密码需为 6-32 位，且同时包含字母和数字");
        }
        if (!rawPwd.equals(confirmPwd)) {
            return RegisterResult.fail("两次输入的密码不一致");
        }
        // 管理员权限不通过注册页面发放
        if (ROLE_ADMIN.equals(targetRole)) {
            return RegisterResult.fail("管理员账号不开放注册，请联系系统管理员");
        }
        if (!ROLE_DOCTOR.equals(targetRole) && !ROLE_NURSE.equals(targetRole)
                && !ROLE_PATIENT.equals(targetRole)) {
            return RegisterResult.fail("请选择注册角色");
        }
        if (business.isEmpty()) {
            return RegisterResult.fail("请填写医生工号、护士工号或住院号");
        }
        if (lambdaQuery().eq(SysUser::getUsername, name).count() > 0) {
            return RegisterResult.fail("用户名已被占用，请更换");
        }

        SysUser user = new SysUser();
        user.setUsername(name);
        user.setPassword(passwordEncoder.encode(rawPwd));
        user.setRole(targetRole);
        // 自助注册后进入待审核状态，需管理员审核通过才能登录
        user.setStatus(STATUS_PENDING);

        // 角色必须绑定已存在的业务记录，与数据库外键约束保持一致
        switch (targetRole) {
            case ROLE_DOCTOR -> {
                if (doctorMapper.selectById(business) == null) {
                    return RegisterResult.fail("医生工号不存在，请核对后重试");
                }
                if (lambdaQuery().eq(SysUser::getDoctorNo, business).count() > 0) {
                    return RegisterResult.fail("该医生工号已注册过账号，请直接登录");
                }
                user.setDoctorNo(business);
            }
            case ROLE_NURSE -> {
                if (nurseMapper.selectById(business) == null) {
                    return RegisterResult.fail("护士工号不存在，请核对后重试");
                }
                if (lambdaQuery().eq(SysUser::getNurseNo, business).count() > 0) {
                    return RegisterResult.fail("该护士工号已注册过账号，请直接登录");
                }
                user.setNurseNo(business);
            }
            default -> {
                if (patientMapper.selectById(business) == null) {
                    return RegisterResult.fail("住院号不存在，请核对后重试");
                }
                if (lambdaQuery().eq(SysUser::getAdmissionNo, business).count() > 0) {
                    return RegisterResult.fail("该住院号已注册过账号，请直接登录");
                }
                user.setAdmissionNo(business);
            }
        }

        try {
            save(user);
        } catch (DuplicateKeyException e) {
            // 并发注册时唯一索引兜底，避免把数据库异常直接抛给用户
            return RegisterResult.fail("用户名或业务编号已被占用，请更换后重试");
        }
        return RegisterResult.ok();
    }

    @Override
    public List<SysUser> listPending() {
        // 只查待审核状态与可审核角色，ADMIN 永远不会进入待审核列表
        return lambdaQuery()
                .eq(SysUser::getStatus, STATUS_PENDING)
                .in(SysUser::getRole, REVIEWABLE_ROLES)
                .orderByDesc(SysUser::getCreatedAt)
                .orderByDesc(SysUser::getId)
                .list();
    }

    @Override
    public ReviewResult approve(Long id, Long operatorId) {
        if (id == null) {
            return ReviewResult.fail("审核失败：缺少账号 ID");
        }
        int rows;
        try {
            // 条件更新：只允许把待审核的业务角色账号置为启用，防止重复审核与越权改动
            rows = baseMapper.update(null, Wrappers.<SysUser>lambdaUpdate()
                    .eq(SysUser::getId, id)
                    .eq(SysUser::getStatus, STATUS_PENDING)
                    .in(SysUser::getRole, REVIEWABLE_ROLES)
                    .set(SysUser::getStatus, STATUS_ENABLED));
        } catch (DataIntegrityViolationException e) {
            log.warn("审核通过失败：数据库约束阻止更新, id={}", id, e);
            return ReviewResult.fail("审核失败：账号数据不满足启用条件");
        }
        if (rows != 1) {
            return ReviewResult.fail("审核失败：账号不存在、已处理或不属于可审核角色");
        }

        SysUser approved = getById(id);
        if (approved != null) {
            log.info("账号审核通过：id={}, 用户名={}, 角色={}, 业务编号={}, 操作管理员={}",
                    approved.getId(), approved.getUsername(), approved.getRole(),
                    businessIdOf(approved), operatorId);
        }
        return ReviewResult.ok("账号已审核通过，用户现在可以登录");
    }

    @Override
    public ReviewResult reject(Long id, Long operatorId) {
        if (id == null) {
            return ReviewResult.fail("拒绝失败：缺少账号 ID");
        }
        SysUser pending = getById(id);
        if (pending == null) {
            return ReviewResult.fail("拒绝失败：账号不存在或已被删除");
        }

        // 删除条件同样锁定 status=0 与业务角色，避免误删已启用账号或管理员
        LambdaQueryWrapper<SysUser> wrapper = Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getId, id)
                .eq(SysUser::getStatus, STATUS_PENDING)
                .in(SysUser::getRole, REVIEWABLE_ROLES);
        int rows;
        try {
            rows = baseMapper.delete(wrapper);
        } catch (DataIntegrityViolationException e) {
            log.warn("拒绝注册申请失败：数据库约束阻止删除, id={}", id, e);
            return ReviewResult.fail("拒绝失败：该账号仍被其他数据引用，无法删除");
        }
        if (rows != 1) {
            return ReviewResult.fail("拒绝失败：账号已处理或不属于待审核范围");
        }

        // 只记录定位所需字段，不记录密码或密码哈希
        log.info("注册申请已拒绝并删除：id={}, 用户名={}, 角色={}, 业务编号={}, 操作管理员={}",
                pending.getId(), pending.getUsername(), pending.getRole(),
                businessIdOf(pending), operatorId);
        return ReviewResult.ok("已拒绝该注册申请，用户名与业务编号已释放");
    }

    /**
     * 取账号绑定的业务编号，用于日志定位。
     */
    private String businessIdOf(SysUser user) {
        return switch (user.getRole() == null ? "" : user.getRole()) {
            case ROLE_DOCTOR -> user.getDoctorNo();
            case ROLE_NURSE -> user.getNurseNo();
            case ROLE_PATIENT -> user.getAdmissionNo();
            default -> null;
        };
    }
}
