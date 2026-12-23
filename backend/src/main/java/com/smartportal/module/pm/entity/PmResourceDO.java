package com.smartportal.module.pm.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 所需资源：人力、设备、环境、预算等 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("pm_resource")
public class PmResourceDO extends PmChildDO {

    private String name;

    /** 数量或说明，如「2 人」「1 套测试环境」 */
    private String amount;

    /** pending 未到位 / ready 已到位 */
    private String status;

    private String note;
}
