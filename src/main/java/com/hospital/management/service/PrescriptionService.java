package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.entity.Prescription;

import java.math.BigDecimal;

/**
 * 处方药品行服务接口（prescription）。
 * 一条记录代表一张处方中的一种药品，处方编号在多行间可重复。
 */
public interface PrescriptionService extends IService<Prescription> {

    /**
     * 新增单条处方药品明细。
     * 处方编号由调用方（管理员）手工填写，不做自动生成。
     */
    Prescription createLine(String prescriptionNo, String drugName, String spec, Integer quantity,
                            BigDecimal cost, String admissionNo, String doctorNo);

    /**
     * 按主键编辑药品明细，只允许修改药品名称、规格、数量与金额。
     * prescription_no、admission_no、doctor_no、时间戳不在可修改范围内。
     */
    Prescription updateLine(Long id, String drugName, String spec, Integer quantity, BigDecimal cost);

    /**
     * 按主键删除单条药品明细，不做整单删除与级联删除。
     */
    void deleteLine(Long id);
}
