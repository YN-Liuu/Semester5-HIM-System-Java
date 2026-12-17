package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Prescription;
import com.hospital.management.mapper.DoctorMapper;
import com.hospital.management.mapper.PatientMapper;
import com.hospital.management.mapper.PrescriptionMapper;
import com.hospital.management.service.PrescriptionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 处方药品行服务实现（prescription）。
 * 仅注入 PatientMapper、DoctorMapper 做关联存在性校验，不注入 PatientService / DoctorService，
 * 避免与 PatientServiceImpl、DoctorController 已有的处方统计形成循环依赖。
 */
@Service
public class PrescriptionServiceImpl extends ServiceImpl<PrescriptionMapper, Prescription>
        implements PrescriptionService {

    /** 与 DECIMAL(10,2) 对齐的单行金额上限 */
    private static final BigDecimal COST_MAX = new BigDecimal("99999999.99");

    private final PatientMapper patientMapper;

    private final DoctorMapper doctorMapper;

    public PrescriptionServiceImpl(PatientMapper patientMapper, DoctorMapper doctorMapper) {
        this.patientMapper = patientMapper;
        this.doctorMapper = doctorMapper;
    }

    @Override
    @Transactional
    public Prescription createLine(String prescriptionNo, String drugName, String spec, Integer quantity,
                                   BigDecimal cost, String admissionNo, String doctorNo) {
        String normalizedNo = trimToEmpty(prescriptionNo);
        String normalizedDrug = trimToEmpty(drugName);
        // spec 在数据库中为 NOT NULL DEFAULT ''，空输入统一归一为空字符串
        String normalizedSpec = trimToEmpty(spec);
        String normalizedAdmissionNo = trimToEmpty(admissionNo);
        String normalizedDoctorNo = trimToEmpty(doctorNo);

        requireText(normalizedNo, "处方编号", 20);
        requireText(normalizedDrug, "药品名称", 100);
        requireMaxLength(normalizedSpec, "规格", 100);
        validateQuantity(quantity);
        validateCost(cost);
        requireText(normalizedAdmissionNo, "患者住院号", 20);
        requireText(normalizedDoctorNo, "医生工号", 20);

        if (patientMapper.selectById(normalizedAdmissionNo) == null) {
            throw new IllegalArgumentException("住院记录 " + normalizedAdmissionNo + " 不存在");
        }
        if (doctorMapper.selectById(normalizedDoctorNo) == null) {
            throw new IllegalArgumentException("医生 " + normalizedDoctorNo + " 不存在");
        }
        // 预检同一处方内相同药品 + 规格，降低重复提交概率；最终仍由唯一键兜底
        if (existsLine(normalizedNo, normalizedDrug, normalizedSpec, null)) {
            throw new IllegalArgumentException(duplicateMessage(normalizedNo, normalizedDrug, normalizedSpec));
        }

        Prescription line = new Prescription();
        line.setPrescriptionNo(normalizedNo);
        line.setDrugName(normalizedDrug);
        line.setSpec(normalizedSpec);
        line.setQuantity(quantity);
        line.setCost(cost);
        line.setAdmissionNo(normalizedAdmissionNo);
        line.setDoctorNo(normalizedDoctorNo);
        // created_at / updated_at 由数据库默认值与 ON UPDATE 维护，不在此赋值
        if (!save(line)) {
            throw new IllegalStateException("处方明细保存失败，请重试");
        }
        return line;
    }

    @Override
    @Transactional
    public Prescription updateLine(Long id, String drugName, String spec, Integer quantity, BigDecimal cost) {
        if (id == null) {
            throw new IllegalArgumentException("处方明细 ID 不能为空");
        }
        Prescription existing = getById(id);
        if (existing == null) {
            throw new IllegalArgumentException("处方明细 " + id + " 不存在或已被删除");
        }

        String normalizedDrug = trimToEmpty(drugName);
        String normalizedSpec = trimToEmpty(spec);
        requireText(normalizedDrug, "药品名称", 100);
        requireMaxLength(normalizedSpec, "规格", 100);
        validateQuantity(quantity);
        validateCost(cost);

        String prescriptionNo = existing.getPrescriptionNo();
        if (existsLine(prescriptionNo, normalizedDrug, normalizedSpec, id)) {
            throw new IllegalArgumentException(duplicateMessage(prescriptionNo, normalizedDrug, normalizedSpec));
        }

        // 只回写允许修改的四个字段，处方编号、住院号、医生工号与时间戳保持原值
        boolean updated = lambdaUpdate()
                .eq(Prescription::getId, id)
                .set(Prescription::getDrugName, normalizedDrug)
                .set(Prescription::getSpec, normalizedSpec)
                .set(Prescription::getQuantity, quantity)
                .set(Prescription::getCost, cost)
                .update();
        if (!updated) {
            throw new IllegalStateException("处方明细 " + id + " 修改失败，请重试");
        }
        return getById(id);
    }

    @Override
    @Transactional
    public void deleteLine(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("处方明细 ID 不能为空");
        }
        if (getById(id) == null) {
            throw new IllegalArgumentException("处方明细 " + id + " 不存在或已被删除");
        }
        if (!removeById(id)) {
            throw new IllegalStateException("处方明细 " + id + " 删除失败，请稍后重试");
        }
    }

    /**
     * 判断同一处方编号下是否存在相同药品与规格的明细；excludeId 用于编辑时排除自身。
     */
    private boolean existsLine(String prescriptionNo, String drugName, String spec, Long excludeId) {
        return count(Wrappers.<Prescription>lambdaQuery()
                .eq(Prescription::getPrescriptionNo, prescriptionNo)
                .eq(Prescription::getDrugName, drugName)
                .eq(Prescription::getSpec, spec)
                .ne(excludeId != null, Prescription::getId, excludeId)) > 0;
    }

    private String duplicateMessage(String prescriptionNo, String drugName, String spec) {
        String specLabel = spec.isEmpty() ? "无规格" : spec;
        return "处方 " + prescriptionNo + " 中已存在药品 " + drugName + "（规格：" + specLabel
                + "），请勿重复添加";
    }

    private void validateQuantity(Integer quantity) {
        if (quantity == null) {
            throw new IllegalArgumentException("数量不能为空");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("数量必须为正整数");
        }
    }

    private void validateCost(BigDecimal cost) {
        if (cost == null) {
            throw new IllegalArgumentException("金额不能为空");
        }
        if (cost.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("金额不能小于0");
        }
        if (cost.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("金额最多保留两位小数");
        }
        if (cost.compareTo(COST_MAX) > 0) {
            throw new IllegalArgumentException("金额不能超过 " + COST_MAX.toPlainString());
        }
    }

    private void requireText(String value, String label, int maxLength) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        requireMaxLength(value, label, maxLength);
    }

    private void requireMaxLength(String value, String label, int maxLength) {
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength + " 个字符");
        }
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
