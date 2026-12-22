package com.smartportal.module.portal.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.entity.UsageLogDO;
import com.smartportal.module.model.mapper.UsageLogMapper;
import com.smartportal.module.model.service.ChatService;
import com.smartportal.module.model.service.ModelProviderService;
import com.smartportal.module.model.service.QuotaService;
import com.smartportal.module.model.spi.ChatMessage;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.entity.TodoDO;
import com.smartportal.module.report.entity.WorkLogDO;
import com.smartportal.module.report.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** AI 今日简报：把待办、工作记录、常用应用、模型用量和异常情况交给模型，归纳成一份可执行的晨报 */
@Service
@RequiredArgsConstructor
public class BriefingService {

    private static final String SCENE = "BRIEFING";
    private static final String SYSTEM_PROMPT = """
            你是「今日简报」助理。请根据给出的今日数据，为用户写一份简短的晨报。
            要求：
            1. 使用简体中文和 Markdown，依次包含「今日重点」「待办提醒」「异常提醒」「一句话建议」四个小节，没有数据的小节省略；
            2. 今日重点归纳已完成的工作和常用的应用，待办提醒列出未完成事项，异常提醒只写数据里出现的费用预警、应用异常和公告；
            3. 只使用给出的数据，不要编造任何事项、数字或结论；
            4. 全文控制在 300 字以内，用短句和列表，不写客套话。""";
    /** 单条工作记录带入提示词的最大长度 */
    private static final int LOG_CHARS = 200;
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.CHINA);

    public record Result(String content, String providerCode, String providerName, LocalDateTime time) {
    }

    private final TodoService todoService;
    private final ReportService reportService;
    private final AppService appService;
    private final NotificationService notificationService;
    private final NoticeService noticeService;
    private final QuotaService quotaService;
    private final ModelProviderService providerService;
    private final UsageLogMapper usageLogMapper;
    private final ChatService chatService;

    public Result generate(Long userId, String providerCode) {
        String facts = facts(userId);
        ModelProviderDO provider = providerService.resolve(providerCode);
        ChatService.Outcome o = chatService.callWithFallback(userId, provider, SYSTEM_PROMPT,
                List.of(ChatMessage.user(facts)), 0.5, SCENE);
        return new Result(o.result().content(), o.provider().getCode(), o.provider().getName(), LocalDateTime.now());
    }

    /** 把今日数据整理成一段纯文本；没有任何数据时提示用户先使用门户 */
    String facts(Long userId) {
        LocalDate today = LocalDate.now();
        List<String> sections = new ArrayList<>();

        List<String> open = new ArrayList<>();
        int doneToday = 0;
        for (TodoDO t : todoService.list(userId)) {
            if (t.getDone() != null && t.getDone() == 1) {
                if (t.getDoneTime() != null && t.getDoneTime().toLocalDate().equals(today)) {
                    doneToday++;
                }
            } else if (open.size() < 8) {
                open.add(t.getContent());
            }
        }
        if (!open.isEmpty() || doneToday > 0) {
            List<String> lines = new ArrayList<>();
            lines.add("今日已完成 " + doneToday + " 项待办");
            open.forEach(c -> lines.add("- 未完成：" + c));
            sections.add("【待办】\n" + String.join("\n", lines));
        }

        List<WorkLogDO> logs = reportService.listLogs(userId, today, today);
        if (!logs.isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (WorkLogDO l : logs.subList(0, Math.min(logs.size(), 5))) {
                String c = l.getContent() == null ? "" : l.getContent();
                lines.add("- " + (c.length() > LOG_CHARS ? c.substring(0, LOG_CHARS) + "…" : c));
            }
            if (logs.size() > 5) {
                lines.add("（另有 " + (logs.size() - 5) + " 条未列出）");
            }
            sections.add("【今日工作记录】\n" + String.join("\n", lines));
        }

        List<AppService.TopApp> apps = appService.topVisitedByUser(userId, 7, 5);
        if (!apps.isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (AppService.TopApp a : apps) {
                lines.add("- " + a.app().getName() + "：" + a.visits() + " 次");
            }
            sections.add("【近 7 天最常打开的应用】\n" + String.join("\n", lines));
        }

        long calls = 0;
        long failed = 0;
        BigDecimal cost = BigDecimal.ZERO;
        for (UsageLogDO l : usageLogMapper.selectList(Wrappers.<UsageLogDO>lambdaQuery()
                .select(UsageLogDO::getCost, UsageLogDO::getSuccess)
                .eq(UsageLogDO::getUserId, userId)
                .ge(UsageLogDO::getCreateTime, today.atStartOfDay()))) {
            calls++;
            if (l.getSuccess() == null || l.getSuccess() != 1) {
                failed++;
            }
            if (l.getCost() != null) {
                cost = cost.add(l.getCost());
            }
        }
        if (calls > 0) {
            sections.add("【今日模型用量】\n- 调用 " + calls + " 次，失败 " + failed + " 次，费用约 ¥"
                    + cost.stripTrailingZeros().toPlainString());
        }

        List<String> warnings = new ArrayList<>();
        for (QuotaService.Alert a : quotaService.alerts()) {
            warnings.add("- 供应商「" + a.name() + "」今日费用已达上限的 " + a.percent() + "%"
                    + (a.blocked() ? "，已停止调用" : ""));
        }
        for (AppDO app : notificationService.downApps(userId)) {
            warnings.add("- 应用「" + app.getName() + "」无法访问"
                    + (Boolean.TRUE.equals(app.getLaunchable()) ? "，可以在工作台一键启动" : ""));
        }
        for (NoticeService.NoticeItem n : noticeService.active(userId)) {
            if (!n.read()) {
                warnings.add("- 未读公告：" + n.title());
            }
        }
        if (!warnings.isEmpty()) {
            sections.add("【需要留意】\n" + String.join("\n", warnings));
        }

        if (sections.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "暂无可汇总的数据：请先添加待办或记录工作内容");
        }
        return "今天是 " + today + " " + WEEKDAY.format(today) + "。\n\n" + String.join("\n\n", sections);
    }
}
