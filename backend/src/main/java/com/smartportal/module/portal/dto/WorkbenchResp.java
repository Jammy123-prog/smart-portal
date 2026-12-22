package com.smartportal.module.portal.dto;

import com.smartportal.module.portal.entity.AppDO;
import lombok.Data;

import java.util.List;

@Data
public class WorkbenchResp {

    private List<Group> groups;

    @Data
    public static class Group {
        private Long id;
        private String code;
        private String name;
        private List<AppDO> apps;
    }
}
