package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Surgery;
import com.hospital.management.mapper.AssistanceMapper;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.SurgeryService;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 手术协助服务实现（assistance）。
 * 校验顺序：参数格式 → 医生/护士二选一 → 协助编号重复 → 手术存在 → 人员存在
 * → 主刀兼任 → 角色白名单 → 同手术重复关联。
 * 先查后写无法彻底消除并发重复写入，最终由 assistance 的主键、
 * uk_assistance_surgery_doctor / uk_assistance_surgery_nurse 与 CHECK 约束兜底，
 * 因此本类不吞掉数据库异常。
 */
@Service
public class AssistanceServiceImpl extends ServiceImpl<AssistanceMapper, Assistance> implements AssistanceService {

    private static final int ASSISTANCE_NO_MAX_LENGTH = 20;

    private static final int SURGERY_NO_MAX_LENGTH = 20;

    private static final int ROLE_MAX_LENGTH = 30;

    /** 医生协助允许的角色 */
    private static final Set<String> DOCTOR_ROLES = Set.of("第一助手", "第二助手");

    /** 护士协助允许的角色 */
    private static final Set<String> NURSE_ROLES = Set.of("器械护士", "巡回护士");

    private final SurgeryService surgeryService;

    private final DoctorService doctorService;

    private final NurseService nurseService;

    public AssistanceServiceImpl(SurgeryService surgeryService,
                                 DoctorService doctorService,
                                 NurseService nurseService) {
        this.surgeryService = surgeryService;
        this.doctorService = doctorService;
        this.nurseService = nurseService;
    }

    @Override
    public Assistance createAssistance(String assistanceNo, String surgeryNo,
                                       String doctorNo, String nurseNo, String role) {
        String normalizedAssistanceNo = requireText(assistanceNo, "协助编号", ASSISTANCE_NO_MAX_LENGTH);
        String normalizedSurgeryNo = requireText(surgeryNo, "手术编号", SURGERY_NO_MAX_LENGTH);
        String normalizedDoctorNo = trimToNull(doctorNo);
        String normalizedNurseNo = trimToNull(nurseNo);
        String normalizedRole = requireText(role, "协助角色", ROLE_MAX_LENGTH);

        if ((normalizedDoctorNo == null) == (normalizedNurseNo == null)) {
            throw new IllegalArgumentException("协助人员必须且只能关联一名医生或一名护士");
        }

        if (getById(normalizedAssistanceNo) != null) {
            throw new IllegalStateException("协助编号 " + normalizedAssistanceNo + " 已存在，请更换编号");
        }

        Surgery surgery = surgeryService.getById(normalizedSurgeryNo);
        if (surgery == null) {
            throw new IllegalStateException("手术记录 " + normalizedSurgeryNo + " 不存在或已被删除");
        }

        Assistance assistance = new Assistance();
        assistance.setAssistanceNo(normalizedAssistanceNo);
        assistance.setSurgeryNo(normalizedSurgeryNo);
        assistance.setRole(normalizedRole);

        if (normalizedDoctorNo != null) {
            if (doctorService.getById(normalizedDoctorNo) == null) {
                throw new IllegalArgumentException("医生 " + normalizedDoctorNo + " 不存在");
            }
            if (normalizedDoctorNo.equals(surgery.getDoctorNo())) {
                throw new IllegalStateException("医生 " + normalizedDoctorNo
                        + " 是手术 " + normalizedSurgeryNo + " 的主刀医生，不能再作为该手术的协助医生");
            }
            requireRoleIn(normalizedRole, DOCTOR_ROLES, "医生协助角色只能是第一助手或第二助手");
            if (isDoctorAssisting(normalizedSurgeryNo, normalizedDoctorNo)) {
                throw new IllegalStateException("医生 " + normalizedDoctorNo
                        + " 已在手术 " + normalizedSurgeryNo + " 的协助名单中，不能重复添加");
            }
            assistance.setDoctorNo(normalizedDoctorNo);
        } else {
            if (nurseService.getById(normalizedNurseNo) == null) {
                throw new IllegalArgumentException("护士 " + normalizedNurseNo + " 不存在");
            }
            requireRoleIn(normalizedRole, NURSE_ROLES, "护士协助角色只能是器械护士或巡回护士");
            if (isNurseAssisting(normalizedSurgeryNo, normalizedNurseNo)) {
                throw new IllegalStateException("护士 " + normalizedNurseNo
                        + " 已在手术 " + normalizedSurgeryNo + " 的协助名单中，不能重复添加");
            }
            assistance.setNurseNo(normalizedNurseNo);
        }

        save(assistance);
        return assistance;
    }

    @Override
    public void updateAssistanceRole(String assistanceNo, String role) {
        String normalizedAssistanceNo = requireText(assistanceNo, "协助编号", ASSISTANCE_NO_MAX_LENGTH);
        String normalizedRole = requireText(role, "协助角色", ROLE_MAX_LENGTH);

        Assistance existing = getById(normalizedAssistanceNo);
        if (existing == null) {
            throw new IllegalStateException("协助记录 " + normalizedAssistanceNo + " 不存在或已被删除");
        }

        // 人员类型以数据库中的原记录为准，不接受请求传入的人员或手术编号
        if (existing.getDoctorNo() != null) {
            requireRoleIn(normalizedRole, DOCTOR_ROLES, "医生协助角色只能是第一助手或第二助手");
        } else {
            requireRoleIn(normalizedRole, NURSE_ROLES, "护士协助角色只能是器械护士或巡回护士");
        }

        // 只更新 role，手术与人员关联保持原值
        update(Wrappers.<Assistance>lambdaUpdate()
                .eq(Assistance::getAssistanceNo, normalizedAssistanceNo)
                .set(Assistance::getRole, normalizedRole));
    }

    @Override
    public long countBySurgery(String surgeryNo) {
        String normalizedSurgeryNo = trimToNull(surgeryNo);
        if (normalizedSurgeryNo == null) {
            return 0L;
        }
        return count(Wrappers.<Assistance>lambdaQuery()
                .eq(Assistance::getSurgeryNo, normalizedSurgeryNo));
    }

    @Override
    public boolean isDoctorAssisting(String surgeryNo, String doctorNo) {
        String normalizedSurgeryNo = trimToNull(surgeryNo);
        String normalizedDoctorNo = trimToNull(doctorNo);
        if (normalizedSurgeryNo == null || normalizedDoctorNo == null) {
            return false;
        }
        return count(Wrappers.<Assistance>lambdaQuery()
                .eq(Assistance::getSurgeryNo, normalizedSurgeryNo)
                .eq(Assistance::getDoctorNo, normalizedDoctorNo)) > 0;
    }

    @Override
    public boolean isNurseAssisting(String surgeryNo, String nurseNo) {
        String normalizedSurgeryNo = trimToNull(surgeryNo);
        String normalizedNurseNo = trimToNull(nurseNo);
        if (normalizedSurgeryNo == null || normalizedNurseNo == null) {
            return false;
        }
        return count(Wrappers.<Assistance>lambdaQuery()
                .eq(Assistance::getSurgeryNo, normalizedSurgeryNo)
                .eq(Assistance::getNurseNo, normalizedNurseNo)) > 0;
    }

    private void requireRoleIn(String role, Set<String> allowedRoles, String message) {
        if (!allowedRoles.contains(role)) {
            throw new IllegalArgumentException(message);
        }
    }

    private String requireText(String value, String label, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
