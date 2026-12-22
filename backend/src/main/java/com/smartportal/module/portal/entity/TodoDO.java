package com.smartportal.module.portal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.smartportal.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("portal_todo")
public class TodoDO extends BaseEntity {

    private Long userId;

    private String content;

    /** 1=已完成 0=未完成 */
    private Integer done;

    private Integer sort;

    /** 完成时间，未完成时为空 */
    private java.time.LocalDateTime doneTime;
}
