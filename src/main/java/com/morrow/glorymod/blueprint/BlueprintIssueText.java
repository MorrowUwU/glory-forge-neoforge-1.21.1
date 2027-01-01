package com.morrow.glorymod.blueprint;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 蓝图校验错误码 / 位置 / 英文消息的中文展示文本（仅用于界面显示，不改变校验逻辑与错误码）。 */
public final class BlueprintIssueText {

    private BlueprintIssueText() {
    }

    /** 错误码中文名称（未知码回退原始名）。 */
    public static String codeName(BlueprintError code) {
        if (code == null) {
            return "未知错误";
        }
        return switch (code) {
            case INVALID_ZIP -> "蓝图压缩包损坏";
            case UNEXPECTED_ENTRY -> "压缩包包含多余文件";
            case PATH_TRAVERSAL -> "非法文件路径";
            case SIZE_LIMIT -> "蓝图体积超限";
            case TOO_MANY_ENTRIES -> "蓝图文件数量过多";
            case MISSING_MANIFEST -> "缺少清单文件";
            case INVALID_JSON -> "JSON 格式错误";
            case INVALID_MANIFEST -> "清单数据无效";
            case UNSUPPORTED_VERSION -> "蓝图版本不支持";
            case INVALID_PART -> "部件数据无效";
            case INVALID_MESH -> "网格数据无效";
            case INVALID_ANIMATION -> "动画数据无效";
            case INVALID_ANIMATION_MARKER -> "动画缺少提交标记";
            case DUPLICATE_PART_ID -> "部件 ID 重复";
            case MISSING_REF -> "引用缺失";
            case REQUIRED_SLOT_MISSING -> "必需槽位缺失";
            case INVALID_FILL -> "填充数据无效";
            case BUDGET_EXCEEDED -> "体积超出预算";
            case INVALID_BUDGET -> "体积预算与几何不符";
            case INVALID_TRANSFORM -> "变换数据无效";
            case INVALID_LINK -> "端口连接无效";
            case INVALID_FORM -> "形态数据无效";
            case INVALID_DUAL -> "双持分组无效";
        };
    }

    /** 校验位置显示为可读中文（如 parts/blade.json → 部件 blade）。 */
    public static String location(String loc) {
        if (loc == null || loc.isBlank()) {
            return "蓝图";
        }
        String s = loc.trim();
        if ("manifest.requiredSlots".equals(s)) {
            return "必需槽位配置";
        }
        Matcher m = Pattern.compile("manifest\\.forms\\[(.+)]").matcher(s);
        if (m.matches()) {
            return "形态「" + m.group(1) + "」";
        }
        m = Pattern.compile("parts/(.+)\\.json").matcher(s);
        if (m.matches()) {
            return "部件 " + m.group(1);
        }
        m = Pattern.compile("meshes/(.+)\\.json").matcher(s);
        if (m.matches()) {
            return "网格 " + m.group(1);
        }
        m = Pattern.compile("animations/(.+)\\.json").matcher(s);
        if (m.matches()) {
            return "动画 " + m.group(1);
        }
        return s;
    }

    /** 将 BlueprintValidator 的英文消息翻译为中文，未覆盖的消息原样返回。 */
    public static String message(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String msg = raw.trim();
        String t = match(msg, "duplicate part id '(.+)'", "部件 ID「$1」重复");
        if (t != null) return t;
        t = match(msg, "required slot '(.+)' has no part", "槽位「$1」没有对应部件");
        if (t != null) return t;
        t = match(msg, "animation '(.+)' not found in blueprint", "找不到动画「$1」");
        if (t != null) return t;
        t = match(msg, "mesh '(.+)' not found in blueprint", "找不到网格「$1」");
        if (t != null) return t;
        t = match(msg, "slot '(.+)' is not declared in manifest\\.slotTemplates", "槽位「$1」未在清单 slotTemplates 中声明");
        if (t != null) return t;
        t = match(msg, "filled (\\d+)mb exceeds budget (\\d+)mb", "已填体积 $1mb 超过体积预算 $2mb");
        if (t != null) return t;
        t = match(msg, "budgetMb (\\d+) is below geometric volume (\\d+)mb", "体积预算 $1mb 低于几何体积 $2mb");
        if (t != null) return t;
        t = match(msg, "first form weaponType '(.+)' must equal primaryWeaponType '(.+)'",
                "第一个形态的武器类型「$1」必须与主武器类型「$2」一致");
        if (t != null) return t;
        t = match(msg, "form dual invalid: (.+)", "双持分组无效：$1");
        if (t != null) return t;
        t = match(msg, "duplicate port '(.+)'", "端口「$1」重复");
        if (t != null) return t;
        t = match(msg, "link target '(.+)' does not exist", "连接目标「$1」不存在");
        if (t != null) return t;
        t = match(msg, "link uses unknown local port '(.+)'", "连接使用了未知的本地端口「$1」");
        if (t != null) return t;
        t = match(msg, "target '(.+)' has no port '(.+)'", "目标「$1」没有端口「$2」");
        if (t != null) return t;
        return switch (msg) {
            case "budgetMb must be > 0" -> "体积预算必须大于 0";
            case "fill volumeMb must be > 0" -> "填充体积必须大于 0";
            case "fill group must not be blank when present" -> "材质组不能为空";
            case "fill form must not be blank when present" -> "材料形态不能为空";
            case "transform contains non-finite values or non-positive scale" -> "变换包含无效数值或非正缩放";
            case "rot must be a quaternion [x,y,z,w]" -> "旋转必须为四元数 [x,y,z,w]";
            case "rot contains non-finite values" -> "旋转包含无效数值";
            case "part cannot link to itself" -> "部件不能连接到自身";
            case "animation must contain at least one commit_form marker" -> "切换动画必须包含至少一个 commit_form（提交形态）标记";
            default -> msg;
        };
    }

    /** 单条校验结果的完整中文行：错误码名称 + 位置 + 原因（不含“错误/警告”前缀）。 */
    public static String format(BlueprintValidator.Issue issue) {
        if (issue == null) {
            return "";
        }
        String body = message(issue.message());
        String loc = location(issue.location());
        if (body.isEmpty()) {
            return codeName(issue.code()) + "  " + loc;
        }
        return codeName(issue.code()) + "  " + loc + "：" + body;
    }

    private static String match(String msg, String regex, String replacement) {
        Matcher m = Pattern.compile(regex).matcher(msg);
        return m.matches() ? m.replaceFirst(replacement) : null;
    }
}
