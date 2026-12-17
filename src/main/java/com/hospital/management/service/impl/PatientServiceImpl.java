package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Prescription;
import com.hospital.management.entity.Receipt;
import com.hospital.management.entity.Surgery;
import com.hospital.management.entity.SysUser;
import com.hospital.management.mapper.PatientMapper;
import com.hospital.management.service.BedService;
import com.hospital.management.service.DiagnosisService;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.PrescriptionService;
import com.hospital.management.service.ReceiptService;
import com.hospital.management.service.SurgeryService;
import com.hospital.management.service.SysUserService;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 病人住院记录服务实现（patient）。
 * 床位状态与患者记录的所有写操作都在同一事务内完成，
 * 抢占床位一律使用带 is_vacant = 1 条件的 UPDATE 并校验受影响行数，避免并发重复分床。
 */
@Service
public class PatientServiceImpl extends ServiceImpl<PatientMapper, Patient> implements PatientService {

    private static final DateTimeFormatter ADMISSION_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String ADMISSION_NO_PREFIX = "ZY";

    private static final int ADMISSION_NO_MAX_ATTEMPTS = 5;

    private static final int NAME_MAX_LENGTH = 50;

    private static final int ADDRESS_MAX_LENGTH = 200;

    private static final String GENDER_MALE = "M";

    private static final String GENDER_FEMALE = "F";

    private final BedService bedService;

    private final DiagnosisService diagnosisService;

    private final ReceiptService receiptService;

    private final PrescriptionService prescriptionService;

    private final SurgeryService surgeryService;

    private final SysUserService sysUserService;

    private final TransactionTemplate transactionTemplate;

    public PatientServiceImpl(BedService bedService,
                              DiagnosisService diagnosisService,
                              ReceiptService receiptService,
                              PrescriptionService prescriptionService,
                              SurgeryService surgeryService,
                              SysUserService sysUserService,
                              PlatformTransactionManager transactionManager) {
        this.bedService = bedService;
        this.diagnosisService = diagnosisService;
        this.receiptService = receiptService;
        this.prescriptionService = prescriptionService;
        this.surgeryService = surgeryService;
        this.sysUserService = sysUserService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 入院登记。
     * 住院号由「读取当日最大号 + 1」生成，最终唯一性由 admission_no 主键保证；
     * 每次尝试都在独立事务内完成（抢占床位 + 写入记录），发生主键冲突或死锁时整体回滚后重试，
     * 因此不会出现半提交，也不会覆盖已有记录。
     */
    @Override
    public Patient admit(String name, String gender, String address, LocalDate admissionDate, String bedId) {
        String normalizedName = trimToEmpty(name);
        String normalizedGender = trimToEmpty(gender).toUpperCase();
        String normalizedAddress = trimToNull(address);
        validateBasicInfo(normalizedName, normalizedGender, normalizedAddress);
        if (admissionDate == null) {
            throw new IllegalArgumentException("入院日期不能为空");
        }
        String normalizedBedId = (bedId == null || bedId.isBlank()) ? null : bedId.trim();

        for (int attempt = 1; attempt <= ADMISSION_NO_MAX_ATTEMPTS; attempt++) {
            try {
                return transactionTemplate.execute(status -> doAdmit(
                        normalizedName, normalizedGender, normalizedAddress, admissionDate, normalizedBedId));
            } catch (DuplicateKeyException | DeadlockLoserDataAccessException ex) {
                if (attempt == ADMISSION_NO_MAX_ATTEMPTS) {
                    throw new IllegalStateException("住院号生成冲突，请稍后重试", ex);
                }
            }
        }
        throw new IllegalStateException("住院号生成失败，请稍后重试");
    }

    private Patient doAdmit(String name, String gender, String address,
                            LocalDate admissionDate, String bedId) {
        Bed claimedBed = bedId == null ? null : claimBed(bedId);

        Patient patient = new Patient();
        patient.setAdmissionNo(nextAdmissionNo(ADMISSION_NO_PREFIX + admissionDate.format(ADMISSION_NO_DATE)));
        patient.setName(name);
        patient.setGender(gender);
        patient.setAddress(address);
        patient.setAdmissionDate(admissionDate);
        if (claimedBed != null) {
            patient.setBedId(claimedBed.getBedId());
            patient.setWardNo(claimedBed.getWardNo());
        }
        save(patient);
        return patient;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateBasicInfo(String admissionNo, String name, String gender, String address) {
        String normalizedNo = trimToEmpty(admissionNo);
        requireRecord(normalizedNo);

        String normalizedName = trimToEmpty(name);
        String normalizedGender = trimToEmpty(gender).toUpperCase();
        String normalizedAddress = trimToNull(address);
        validateBasicInfo(normalizedName, normalizedGender, normalizedAddress);

        // 只更新允许修改的字段，床位、住院日期与时间戳均不受影响
        update(Wrappers.<Patient>lambdaUpdate()
                .eq(Patient::getAdmissionNo, normalizedNo)
                .set(Patient::getName, normalizedName)
                .set(Patient::getGender, normalizedGender)
                .set(Patient::getAddress, normalizedAddress));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignBed(String admissionNo, String bedId) {
        String normalizedNo = trimToEmpty(admissionNo);
        Patient patient = requireInHospital(normalizedNo);
        if (patient.getBedId() != null) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 已分配病床，如需更换请使用转床");
        }
        if (bedId == null || bedId.isBlank()) {
            throw new IllegalArgumentException("病床编号不能为空");
        }

        Bed bed = claimBed(bedId.trim());
        boolean updated = update(Wrappers.<Patient>lambdaUpdate()
                .eq(Patient::getAdmissionNo, normalizedNo)
                .isNull(Patient::getBedId)
                .set(Patient::getBedId, bed.getBedId())
                .set(Patient::getWardNo, bed.getWardNo()));
        if (!updated) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 分床失败，请重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void transferBed(String admissionNo, String newBedId) {
        String normalizedNo = trimToEmpty(admissionNo);
        Patient patient = requireInHospital(normalizedNo);
        String oldBedId = patient.getBedId();
        if (oldBedId == null) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 尚未分配病床，请使用分床");
        }
        if (newBedId == null || newBedId.isBlank()) {
            throw new IllegalArgumentException("新病床编号不能为空");
        }
        String normalizedNewBedId = newBedId.trim();
        if (oldBedId.equals(normalizedNewBedId)) {
            throw new IllegalArgumentException("新病床与当前病床相同，无需转床");
        }

        Bed newBed = claimBed(normalizedNewBedId);
        releaseBed(oldBedId, normalizedNo);

        boolean updated = update(Wrappers.<Patient>lambdaUpdate()
                .eq(Patient::getAdmissionNo, normalizedNo)
                .eq(Patient::getBedId, oldBedId)
                .set(Patient::getBedId, newBed.getBedId())
                .set(Patient::getWardNo, newBed.getWardNo()));
        if (!updated) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 转床失败，请重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void discharge(String admissionNo, LocalDate dischargeDate) {
        String normalizedNo = trimToEmpty(admissionNo);
        Patient patient = requireInHospital(normalizedNo);
        if (dischargeDate == null) {
            throw new IllegalArgumentException("出院日期不能为空");
        }
        if (dischargeDate.isBefore(patient.getAdmissionDate())) {
            throw new IllegalArgumentException("出院日期不能早于入院日期");
        }

        boolean updated = update(Wrappers.<Patient>lambdaUpdate()
                .eq(Patient::getAdmissionNo, normalizedNo)
                .isNull(Patient::getDischargeDate)
                .set(Patient::getDischargeDate, dischargeDate));
        if (!updated) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 出院失败，可能已被办理出院");
        }

        // 保留 bed_id 与 ward_no 作为历史追溯，仅释放床位占用
        if (patient.getBedId() != null) {
            releaseBed(patient.getBedId(), normalizedNo);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRecord(String admissionNo) {
        String normalizedNo = trimToEmpty(admissionNo);
        Patient patient = requireRecord(normalizedNo);

        if (patient.getDischargeDate() == null) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 仍在院，请先办理出院");
        }

        long diagnosisCount = diagnosisService.count(
                Wrappers.<Diagnosis>lambdaQuery().eq(Diagnosis::getAdmissionNo, normalizedNo));
        long receiptCount = receiptService.count(
                Wrappers.<Receipt>lambdaQuery().eq(Receipt::getAdmissionNo, normalizedNo));
        long prescriptionCount = prescriptionService.count(
                Wrappers.<Prescription>lambdaQuery().eq(Prescription::getAdmissionNo, normalizedNo));
        long surgeryCount = surgeryService.count(
                Wrappers.<Surgery>lambdaQuery().eq(Surgery::getAdmissionNo, normalizedNo));
        long accountCount = sysUserService.count(
                Wrappers.<SysUser>lambdaQuery().eq(SysUser::getAdmissionNo, normalizedNo));

        List<String> reasons = new ArrayList<>();
        if (diagnosisCount > 0) {
            reasons.add(diagnosisCount + " 份诊断书");
        }
        if (receiptCount > 0) {
            reasons.add(receiptCount + " 张收据");
        }
        if (prescriptionCount > 0) {
            reasons.add(prescriptionCount + " 张处方");
        }
        if (surgeryCount > 0) {
            reasons.add(surgeryCount + " 台手术");
        }
        if (accountCount > 0) {
            reasons.add(accountCount + " 个登录账号");
        }
        if (!reasons.isEmpty()) {
            throw new IllegalStateException("住院记录 " + normalizedNo + " 无法删除：仍关联 "
                    + String.join("、", reasons));
        }

        removeById(normalizedNo);
    }

    /**
     * 原子抢占床位：只有 is_vacant = 1 时才更新成功。
     */
    private Bed claimBed(String bedId) {
        Bed bed = bedService.getById(bedId);
        if (bed == null) {
            throw new IllegalArgumentException("病床 " + bedId + " 不存在");
        }
        boolean claimed = bedService.update(Wrappers.<Bed>lambdaUpdate()
                .eq(Bed::getBedId, bedId)
                .eq(Bed::getIsVacant, true)
                .set(Bed::getIsVacant, false));
        if (!claimed) {
            throw new IllegalStateException("病床 " + bedId + " 已被占用，无法分配");
        }
        return bed;
    }

    /**
     * 释放床位：先确认没有其他在院患者占用，再做条件更新，避免误释放。
     */
    private void releaseBed(String bedId, String admissionNo) {
        long otherInHospital = count(Wrappers.<Patient>lambdaQuery()
                .eq(Patient::getBedId, bedId)
                .isNull(Patient::getDischargeDate)
                .ne(Patient::getAdmissionNo, admissionNo));
        if (otherInHospital > 0) {
            throw new IllegalStateException("病床 " + bedId + " 仍有其他在院患者，无法释放");
        }
        boolean released = bedService.update(Wrappers.<Bed>lambdaUpdate()
                .eq(Bed::getBedId, bedId)
                .eq(Bed::getIsVacant, false)
                .set(Bed::getIsVacant, true));
        if (!released) {
            throw new IllegalStateException("病床 " + bedId + " 当前不处于占用状态，数据不一致，操作已回滚");
        }
    }

    /**
     * 当日住院号：读取当前事务可见的当日最大编号并 +1。
     * 并发冲突由 admission_no 主键拦截，调用方在独立事务中重试。
     */
    private String nextAdmissionNo(String prefix) {
        Patient latest = getOne(Wrappers.<Patient>lambdaQuery()
                .likeRight(Patient::getAdmissionNo, prefix)
                .orderByDesc(Patient::getAdmissionNo)
                .last("LIMIT 1"), false);
        int next = 1;
        if (latest != null && latest.getAdmissionNo().length() > prefix.length()) {
            String suffix = latest.getAdmissionNo().substring(prefix.length());
            if (suffix.matches("\\d{3}")) {
                next = Integer.parseInt(suffix) + 1;
            }
        }
        if (next > 999) {
            throw new IllegalStateException("当日住院号已用尽，请联系管理员");
        }
        return prefix + String.format("%03d", next);
    }

    private Patient requireRecord(String admissionNo) {
        if (admissionNo == null || admissionNo.isEmpty()) {
            throw new IllegalArgumentException("住院号不能为空");
        }
        Patient patient = getById(admissionNo);
        if (patient == null) {
            throw new IllegalStateException("住院记录 " + admissionNo + " 不存在或已被删除");
        }
        return patient;
    }

    private Patient requireInHospital(String admissionNo) {
        Patient patient = requireRecord(admissionNo);
        if (patient.getDischargeDate() != null) {
            throw new IllegalStateException("住院记录 " + admissionNo + " 已出院，无法执行该操作");
        }
        return patient;
    }

    private void validateBasicInfo(String name, String gender, String address) {
        if (name.isEmpty()) {
            throw new IllegalArgumentException("姓名不能为空");
        }
        if (name.length() > NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("姓名长度不能超过 " + NAME_MAX_LENGTH + " 个字符");
        }
        if (!GENDER_MALE.equals(gender) && !GENDER_FEMALE.equals(gender)) {
            throw new IllegalArgumentException("性别只能是 M 或 F");
        }
        if (address != null && address.length() > ADDRESS_MAX_LENGTH) {
            throw new IllegalArgumentException("地址长度不能超过 " + ADDRESS_MAX_LENGTH + " 个字符");
        }
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
