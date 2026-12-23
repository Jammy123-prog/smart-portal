package com.smartportal.module.travel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 一次出差：起止日期、地点、事项 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_trip")
public class TripDO extends BaseEntity {

    private Long userId;

    private LocalDate startDate;

    private LocalDate endDate;

    /** 目的地（城市或地点） */
    private String destination;

    private String purpose;

    /** 类型：project 项目交付 / visit 客户拜访 / meeting 会议培训 / biz 商务拓展 / other 其他 */
    private String type;

    private String remark;
}
