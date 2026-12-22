package com.smartportal.module.model.controller;

import com.smartportal.common.R;
import com.smartportal.module.model.dto.AgentSaveReq;
import com.smartportal.module.model.entity.AgentDO;
import com.smartportal.module.model.service.AgentService;
import com.smartportal.security.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "智能体")
@RestController
@RequestMapping("/api/model/agents")
@RequiredArgsConstructor
public class AgentController {

    private final AgentService agentService;

    @Operation(summary = "启用中的智能体（所有用户可见）")
    @GetMapping
    public R<List<AgentDO>> listEnabled() {
        return R.ok(agentService.listEnabled());
    }

    @Operation(summary = "全部智能体")
    @GetMapping("/all")
    @RequireAdmin
    public R<List<AgentDO>> list() {
        return R.ok(agentService.list());
    }

    @Operation(summary = "新增/修改智能体")
    @PostMapping
    @RequireAdmin
    public R<AgentDO> save(@Valid @RequestBody AgentSaveReq req) {
        return R.ok(agentService.save(req));
    }

    @Operation(summary = "删除智能体")
    @DeleteMapping("/{id}")
    @RequireAdmin
    public R<Void> delete(@PathVariable Long id) {
        agentService.delete(id);
        return R.ok();
    }
}
