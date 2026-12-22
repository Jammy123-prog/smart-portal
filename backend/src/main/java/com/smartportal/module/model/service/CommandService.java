package com.smartportal.module.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartportal.common.BusinessException;
import com.smartportal.module.model.entity.ModelProviderDO;
import com.smartportal.module.model.spi.ChatMessage;
import com.smartportal.module.model.spi.ChatModelClientFactory;
import com.smartportal.module.model.spi.ChatRequest;
import com.smartportal.module.portal.entity.AppDO;
import com.smartportal.module.portal.service.AppService;
import com.smartportal.module.portal.service.TodoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自然语言指令：把一句话转换成门户操作（打开应用、跳转页面、搜索、新建待办、查用量）。
 * <p>意图明确的话（如“打开 GitLab”）直接在本地解析，不调用模型；其余情况交给模型判断，
 * 模型不可用或无法理解时退化为“带去 AI 助手继续对话”。
 */
@Service
@RequiredArgsConstructor
public class CommandService {

    private static final String SCENE_COMMAND = "COMMAND";
    private static final int TIMEOUT_SECONDS = 20;
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Pattern OPEN = Pattern.compile("^(?:请|请你|麻烦)?(?:帮我|帮忙|给我)?(?:打开|启动|进入|运行|访问|跳转到|转到)\\s*(.+)$");
    private static final Pattern SEARCH = Pattern.compile("^(?:请|请你|麻烦)?(?:帮我|帮忙|给我)?(?:搜索|查找|找一下|找找|搜一下)\\s*(.+)$");
    private static final Pattern TODO = Pattern.compile("^(?:请|请你|麻烦)?(?:帮我|帮忙)?(?:新增|添加|记一下|记住|创建)(?:一条|一个)?待办[：:\\s]*(.+)$");
    private static final String[] TRAILERS = {"的页面", "页面", "这个应用", "应用", "网页", "网站", "这个"};

    private static final Map<String, String[]> PAGES = Map.of(
            "workbench", new String[]{"工作台", "首页"},
            "dashboard", new String[]{"看板", "数据", "统计页"},
            "chat", new String[]{"ai助手", "ai 助手", "助手", "聊天", "对话页", "对话"},
            "report", new String[]{"周报助手", "周报"},
            "apps", new String[]{"应用管理"},
            "models", new String[]{"模型管理", "模型设置"},
            "users", new String[]{"用户管理"});

    /** kind：open_app 打开应用 / go 跳转页面 / search 搜索 / chat 带去 AI 助手 / none 仅提示 */
    public record Action(String kind, Long appId, String route, String keyword, String prompt) {
    }

    public record CommandResult(String message, Action action) {
    }

    private final ModelProviderService providerService;
    private final UsageLogger usageLogger;
    private final ChatModelClientFactory clientFactory;
    private final AppService appService;
    private final TodoService todoService;
    private final UsageStatService usageStatService;

    public CommandResult interpret(Long userId, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return chat(t);
        }
        CommandResult local = parseLocally(userId, t);
        if (!"chat".equals(local.action().kind())) {
            return local;
        }
        return byModel(userId, t).orElse(local);
    }

    // ---------- 本地解析 ----------

    private CommandResult parseLocally(Long userId, String text) {
        Matcher m = TODO.matcher(text);
        if (m.matches()) {
            return addTodo(userId, m.group(1).trim());
        }
        m = OPEN.matcher(text);
        if (m.matches()) {
            String name = stripTrailers(m.group(1).trim());
            String page = pageOf(name);
            if (page != null) {
                return go(page);
            }
            AppDO app = findApp(name);
            if (app != null) {
                return openApp(app);
            }
            return search(name);
        }
        m = SEARCH.matcher(text);
        if (m.matches()) {
            return search(stripTrailers(m.group(1).trim()));
        }
        return chat(text);
    }

    private static String stripTrailers(String s) {
        String out = s;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String t : TRAILERS) {
                if (out.length() > t.length() && out.endsWith(t)) {
                    out = out.substring(0, out.length() - t.length()).trim();
                    changed = true;
                }
            }
        }
        return out;
    }

    private static String pageOf(String name) {
        String n = name.toLowerCase(Locale.ROOT).replace(" ", "");
        for (Map.Entry<String, String[]> e : PAGES.entrySet()) {
            for (String kw : e.getValue()) {
                if (n.equals(kw) || n.endsWith(kw)) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    private AppDO findApp(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        AppDO best = null;
        for (AppDO a : appService.listEnabled()) {
            String an = a.getName() == null ? "" : a.getName().toLowerCase(Locale.ROOT);
            if (an.isEmpty()) {
                continue;
            }
            boolean hit = an.equals(n) || an.contains(n) || n.contains(an);
            if (hit && (best == null || an.length() > best.getName().length())) {
                best = a;
            }
        }
        return best;
    }

    private AppDO findAppById(Long id) {
        if (id == null) {
            return null;
        }
        for (AppDO a : appService.listEnabled()) {
            if (id.equals(a.getId())) {
                return a;
            }
        }
        return null;
    }

    // ---------- 模型解析 ----------

    private Optional<CommandResult> byModel(Long userId, String text) {
        ModelProviderDO p;
        try {
            p = ModelProviderService.withTimeout(providerService.resolve(null), TIMEOUT_SECONDS);
        } catch (BusinessException e) {
            return Optional.empty(); // 没有可用模型，退化为本地解析结果
        }
        long start = System.currentTimeMillis();
        try {
            String reply = clientFactory.get(p.getType())
                    .chat(p, new ChatRequest(List.of(ChatMessage.system(promptOf()), ChatMessage.user(text)), 0.0, 300))
                    .content();
            usageLogger.log(userId, p, null, null, promptOf() + text, reply,
                    System.currentTimeMillis() - start, true, null, SCENE_COMMAND);
            return Optional.of(handle(userId, text, parseJson(reply)));
        } catch (BusinessException e) {
            usageLogger.log(userId, p, null, null, null, "", System.currentTimeMillis() - start, false,
                    e.getMessage(), SCENE_COMMAND);
            return Optional.empty();
        }
    }

    private String promptOf() {
        StringBuilder apps = new StringBuilder();
        for (AppDO a : appService.listEnabled()) {
            apps.append(a.getId()).append(':').append(a.getName()).append(", ");
        }
        return """
                你是一个门户系统的指令助手。根据用户的输入判断意图，并只输出一个 JSON 对象，不要输出任何其他内容。
                可用工具：
                search_apps    参数 keyword          搜索应用
                open_app       参数 appId           打开应用，appId 必须取自下方应用列表
                open_page      参数 page            打开页面，page 只能是：workbench、dashboard、chat、report、apps、models、users 之一
                create_todo    参数 content         新建一条待办
                usage_stats    参数 days             查询模型调用统计
                reply          参数 text             其他情况：简短回复用户，或说明无法完成的原因
                应用列表（id:名称）：%s
                输出格式：{"tool":"工具名","arguments":{参数}}
                判断原则：只有用户明确要搜索应用时才用 search_apps；闲聊、提问、写作等一律用 reply。
                """.formatted(apps);
    }

    private JsonNode parseJson(String s) {
        if (s == null) {
            return null;
        }
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) {
            return null;
        }
        try {
            return JSON.readTree(s.substring(a, b + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private CommandResult handle(Long userId, String text, JsonNode node) {
        String tool = node == null ? "reply" : node.path("tool").asText("reply");
        JsonNode args = node == null ? JSON.createObjectNode() : node.path("arguments");
        switch (tool) {
            case "search_apps" -> {
                String kw = args.path("keyword").asText("").trim();
                return kw.isEmpty() ? chat(text) : search(kw);
            }
            case "open_app" -> {
                AppDO byId = findAppById(args.path("appId").asLong(0));
                if (byId != null) {
                    return openApp(byId);
                }
                String name = args.path("name").asText("").trim();
                AppDO byName = name.isEmpty() ? null : findApp(name);
                return byName != null ? openApp(byName) : chat(text);
            }
            case "open_page" -> {
                String page = args.path("page").asText("").trim().toLowerCase(Locale.ROOT);
                return PAGES.containsKey(page) ? go(page) : chat(text);
            }
            case "create_todo" -> {
                String content = args.path("content").asText("").trim();
                return content.isEmpty() ? chat(text) : addTodo(userId, content);
            }
            case "usage_stats" -> {
                int days = args.path("days").asInt(7);
                return usage(Math.max(1, Math.min(days, 90)));
            }
            default -> {
                String say = args.path("text").asText("").trim();
                CommandResult r = chat(text);
                return say.isEmpty() ? r : new CommandResult(say, r.action());
            }
        }
    }

    // ---------- 结果构造 ----------

    private CommandResult addTodo(Long userId, String content) {
        todoService.add(userId, content);
        return new CommandResult("已添加待办：" + content, new Action("none", null, null, null, null));
    }

    private CommandResult openApp(AppDO app) {
        return new CommandResult("正在打开「" + app.getName() + "」", new Action("open_app", app.getId(), null, null, null));
    }

    private CommandResult go(String page) {
        return new CommandResult("正在跳转", new Action("go", null, "/" + page, null, null));
    }

    private CommandResult search(String keyword) {
        return new CommandResult("找到与“" + keyword + "”相关的应用", new Action("search", null, null, keyword, null));
    }

    private CommandResult usage(int days) {
        UsageStatService.Stats s = usageStatService.stats(days);
        UsageStatService.Overview o = s.overview();
        String cost = o.cost() == null || o.cost().signum() == 0 ? ""
                : "，费用约 ¥" + o.cost().setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        String message = "近 " + days + " 天模型调用 " + o.calls() + " 次，成功率 " + o.successRate() + "%，"
                + "消耗 " + o.tokens() + " token" + cost;
        return new CommandResult(message, new Action("none", null, "/dashboard", null, null));
    }

    private static CommandResult chat(String text) {
        return new CommandResult("", new Action("chat", null, "/chat", null, text));
    }
}
