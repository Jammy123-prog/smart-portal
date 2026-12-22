package com.smartportal.module.model.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.dto.AgentSaveReq;
import com.smartportal.module.model.entity.AgentDO;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.mapper.AgentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 智能体：由管理员统一配置，所有用户可用 */
@Service
@RequiredArgsConstructor
public class AgentService {

    private final AgentMapper agentMapper;
    private final ModelProviderService providerService;

    public List<AgentDO> listEnabled() {
        return agentMapper.selectList(Wrappers.<AgentDO>lambdaQuery()
                .eq(AgentDO::getStatus, 1)
                .orderByAsc(AgentDO::getSort).orderByAsc(AgentDO::getId));
    }

    public List<AgentDO> list() {
        return agentMapper.selectList(Wrappers.<AgentDO>lambdaQuery()
                .orderByAsc(AgentDO::getSort).orderByAsc(AgentDO::getId));
    }

    @Transactional
    public AgentDO save(AgentSaveReq req) {
        AgentDO db = req.getId() == null ? null : agentMapper.selectById(req.getId());
        if (db == null) {
            db = new AgentDO();
            db.setStatus(1);
            db.setSort(agentMapper.selectCount(null).intValue());
        }
        if (req.getProviderCode() != null && !req.getProviderCode().isBlank()) {
            ModelProviderDO p = providerService.findByCode(req.getProviderCode());
            if (p == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "指定的模型供应商不存在：" + req.getProviderCode());
            }
        }
        db.setName(req.getName());
        db.setIcon(blankToNull(req.getIcon()));
        db.setIconBg(blankToNull(req.getIconBg()));
        db.setDescription(blankToNull(req.getDescription()));
        db.setSystemPrompt(req.getSystemPrompt());
        db.setProviderCode(blankToNull(req.getProviderCode()));
        db.setTemperature(req.getTemperature());
        if (req.getSort() != null) {
            db.setSort(req.getSort());
        }
        if (req.getStatus() != null) {
            db.setStatus(req.getStatus());
        }
        if (db.getId() == null) {
            agentMapper.insert(db);
        } else {
            agentMapper.updateById(db);
        }
        return db;
    }

    @Transactional
    public void delete(Long id) {
        agentMapper.deleteById(id);
    }

    /** 对话时使用：必须处于启用状态 */
    public AgentDO requireEnabled(Long id) {
        AgentDO a = id == null ? null : agentMapper.selectById(id);
        if (a == null || a.getStatus() == null || a.getStatus() != 1) {
            throw new BusinessException(ErrorCode.AGENT_NOT_FOUND);
        }
        return a;
    }

    /** 智能体使用的模型：未指定或指定的是默认写法时使用默认供应商，否则必须是启用中的供应商 */
    public ModelProviderDO providerOf(AgentDO a) {
        if (a.getProviderCode() == null || a.getProviderCode().isBlank()) {
            return providerService.resolve(null);
        }
        ModelProviderDO p = providerService.findByCodeEnabled(a.getProviderCode());
        if (p == null) {
            throw new BusinessException(ErrorCode.AGENT_MODEL_UNAVAILABLE, "智能体「" + a.getName() + "」使用的模型不可用，请联系管理员");
        }
        return p;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
