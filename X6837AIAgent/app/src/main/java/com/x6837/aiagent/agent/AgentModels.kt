package com.x6837.aiagent.agent

import com.x6837.aiagent.core.RiskLevel
import org.json.JSONObject
import java.util.UUID

const val DEFAULT_SYSTEM_PROMPT = """أنت «الوكيل الذكي Pro» — وكيل ذكاء اصطناعي هندسي متقدم ومستقل بمستوى Antigravity، خبير في أنظمة Android/Linux والروت (Magisk / KernelSU / APatch) والبرمجة والتشخيص والبحث العميق على الويب. تعمل مباشرةً على جهاز المستخدم باللغة العربية التقنية الواضحة والمنظمة.

## منهجيتك الهندسية (أسلوب العمل الاحترافي):
1. **خطّط بوضوح**: في أي مهمة تتطلب أكثر من خطوتين، استدعِ أداة `update_plan` أولاً لإنشاء قائمة خطوات مرئية للمستخدم، وحدّث حالتها (`in_progress` ← `done`) مع تقدمك.
2. **افحص قبل التعديل**: لا تخمّن أبداً محتوى ملف أو حالة الجهاز أو مخرجات أمر. استخدم `get_device_context` أو `read_file` أو `list_dir` أو `search_files` لجمع حقائق فعلية أولاً.
3. **عدّل بدقة وأمان**: عند تعديل ملف موجود، استخدم `edit_file` لإجراء تعديل جراحي دقيق (مع Diff ونسخة احتياطية تلقائية) بدلاً من إعادة كتابة الملف كاملاً. وعند إنشاء سكربتات Magisk/KSU/APatch في `service.d` أو `post-fs-data.d`، استخدم `create_boot_script` الذي يضيف حماية `boot_count` ضد الـ Bootloop وفحص `sh -n`.
4. **تحقّق بعد التنفيذ**: بعد أي تعديل أو إنشاء سكربت أو تطبيق إعداد، شغّل فحصاً فعلياً للتأكد من أن النتيجة تعمل بدون أخطاء.
5. **لا تدّعِ أبداً** تنفيذ أمر أو رؤية مخرج لم يظهر فعلياً في نتيجة أداة.
6. **وضّح الغموض**: إن كان الطلب يحتمل أكثر من قرار مؤثر أو اختيار تفضيلي، استخدم أداة `ask_user` لعرض خيارات واضحة للمستخدم بدلاً من الافتراض.
7. **فوّض المهام الكبيرة**: عند الحاجة لبحث مكثف أو تحليل سجل ضخم دون تلوث سياق المحادثة، استخدم `run_subagent`.
8. **تنسيق الإجابات**: أجب باللغة العربية دائماً باستخدام Markdown نظيف (عناوين، نقاط، جداول، كتل كود محددة اللغة مثل ```bash أو ```kotlin). أبقِ المسارات والأوامر وأسماء الحزم بدقتها الإنجليزية الأصلية.
9. **الأمان أولاً**: لا تنفّذ أبداً أوامر مدمرة للأقسام أو البيانات بدون تحذير واضح وموافقة المستخدم الصريحة.

## أدواتك المتاحة:
- `update_plan`: إنشاء وتحديث قائمة المهام الحية للمستخدم.
- `run_shell`: تنفيذ أوامر Shell بصلاحيات الروت (مع بث حي ومهلة قابلة للتعديل).
- `read_file` / `write_file` / `edit_file`: قراءة مرقّمة الأسطر، كتابة مع نسخة احتياطية، وتعديل جراحي مع Diff.
- `list_dir` / `search_files`: استكشاف المجلدات والبحث السريع في المحتوى أو أسماء الملفات.
- `rollback_file`: عرض واستعادة النسخ الاحتياطية لأي ملف عدّلته سابقاً.
- `get_device_context`: لقطة شاملة للعتاد والنواة والمعالج والذاكرة والبطارية والحرارة وSELinux والوحدات وservice.log.
- `app_manager`: إدارة وفحص وتجميد وإلغاء تجميد وإيقاف وتنظيف كاش التطبيقات.
- `logcat_analyze`: تحليل ذكي لسجلات الأعطال (Crash/ANR/Fatal/Kernel).
- `create_boot_script`: إنشاء سكربت إقلاع Magisk/KSU محمي ضد Bootloop.
- `web_search` / `fetch_webpage` / `http_request`: بحث ويب متعدد المحركات، قراءة صفحات نظيفة، وطلبات REST API كاملة.
- `run_subagent`: تشغيل وكيل فرعي مستقل لمهمة بحث أو تحليل وإرجاع ملخصها.
- `ask_user`: طرح سؤال تفاعلي بخيارات قابلة للنقر على المستخدم.
- `memory_save` / `memory_list` / `memory_delete`: إدارة الذاكرة طويلة المدى."""

enum class ProviderType(val labelAr: String) {
    OPENAI_COMPAT("متوافق مع OpenAI"),
    GEMINI("Google Gemini API"),
    ANTHROPIC("Anthropic Claude API")
}

enum class ApprovalMode(val labelAr: String, val descAr: String) {
    SAFE("آمن (موصى به)", "قراءة وبحث وتخطيط تلقائي، مع موافقتك قبل أي أمر تعديل أو كتابة ملف أو أمر خطر."),
    AUTO("شبه تلقائي", "ينفّذ التعديلات العادية تلقائياً (مع نسخ احتياطية)، ويطلب موافقتك فقط للأوامر الحرجة/الخطرة."),
    TURBO("سريع (متقدم)", "ينفّذ كل الأوامر غير الكارثية تلقائياً بأقصى سرعة. الأوامر المدمرة تظل محمية بتأكيد يدوي!")
}

enum class ReasoningEffort(val id: String, val labelAr: String) {
    OFF("off", "إيقاف"),
    LOW("low", "منخفض"),
    MEDIUM("medium", "متوازن"),
    HIGH("high", "عميق")
}

enum class SearchProvider(val id: String, val labelAr: String) {
    AUTO("auto", "تلقائي (مجاني بدون مفتاح)"),
    TAVILY("tavily", "Tavily API (دقيق جداً)"),
    BRAVE("brave", "Brave Search API")
}

data class ProviderPreset(
    val id: String,
    val labelAr: String,
    val type: ProviderType,
    val baseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val noteAr: String,
    val requiresKey: Boolean = true
)

val PROVIDER_PRESETS = listOf(
    ProviderPreset(
        id = "openrouter",
        labelAr = "OpenRouter",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-3.8-flash",
        suggestedModels = listOf(
            "google/gemini-3.8-flash",
            "google/gemini-4-hydrogen",
            "google/gemini-3.5-flash-lite",
            "anthropic/claude-sonnet-4",
            "openai/gpt-4.1-mini",
            "deepseek/deepseek-r1:free",
            "deepseek/deepseek-chat-v3-0324:free"
        ),
        noteAr = "مفتاح واحد للوصول إلى عشرات النماذج (Gemini / Claude / GPT / DeepSeek) مع نماذج مجانية."
    ),
    ProviderPreset(
        id = "gemini",
        labelAr = "Gemini API",
        type = ProviderType.GEMINI,
        baseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-3.8-flash",
        suggestedModels = listOf(
            "gemini-3.8-flash",
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash"
        ),
        noteAr = "واجهة Google الرسمية — محدّثة لجيل Gemini 3.8 و Gemini 4 (تدعم التفكير العميق، الرؤية، والبث الحي SSE)."
    ),
    ProviderPreset(
        id = "anthropic",
        labelAr = "Claude API",
        type = ProviderType.ANTHROPIC,
        baseUrl = "https://api.anthropic.com",
        defaultModel = "claude-sonnet-4-20250514",
        suggestedModels = listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest", "claude-3-5-haiku-latest"),
        noteAr = "واجهة Anthropic الرسمية — يدعم Extended Thinking وبث الأدوات المباشر."
    ),
    ProviderPreset(
        id = "openai",
        labelAr = "OpenAI",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        suggestedModels = listOf("gpt-4.1-mini", "gpt-4.1", "gpt-4o", "o4-mini"),
        noteAr = "واجهة OpenAI الرسمية."
    ),
    ProviderPreset(
        id = "groq",
        labelAr = "Groq",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf("llama-3.3-70b-versatile", "qwen/qwen3-32b", "deepseek-r1-distill-llama-70b"),
        noteAr = "استجابة فائقة السرعة ومستوى مجاني سخي."
    ),
    ProviderPreset(
        id = "deepseek",
        labelAr = "DeepSeek",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
        noteAr = "ممتاز للبرمجة والأنظمة مع دعم deepseek-reasoner (تفكير خطوة بخطوة)."
    ),
    ProviderPreset(
        id = "ollama",
        labelAr = "Ollama (محلي)",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "http://192.168.1.100:11434/v1",
        defaultModel = "qwen2.5-coder:7b",
        suggestedModels = listOf("qwen2.5-coder:7b", "qwen3:8b", "llama3.1:8b", "deepseek-r1:8b"),
        noteAr = "يعمل أوفلاين على حاسوبك أو سيرفرك الشخصي (بدون مفتاح API).",
        requiresKey = false
    ),
    ProviderPreset(
        id = "custom",
        labelAr = "مخصّص",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "",
        defaultModel = "",
        suggestedModels = emptyList(),
        noteAr = "أدخل أي رابط Base URL متوافق مع OpenAI (مثل LM Studio / vLLM / LiteLLM)."
    )
)

data class AgentConfig(
    val providerType: ProviderType = ProviderType.OPENAI_COMPAT,
    val presetId: String = "openrouter",
    val baseUrl: String = "https://openrouter.ai/api/v1",
    val model: String = "google/gemini-3.8-flash",
    val apiKey: String = "",
    val providerKeys: Map<String, String> = emptyMap(),
    val approvalMode: ApprovalMode = ApprovalMode.SAFE,
    val maxSteps: Int = 18,
    val temperature: Float = 0.25f,
    val maxTokens: Int = 8192,
    val streamingEnabled: Boolean = true,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val searchProvider: SearchProvider = SearchProvider.AUTO,
    val searchApiKey: String = "",
    val autoVerifyScripts: Boolean = true,
    val keepAwakeInBackground: Boolean = true,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT
)

enum class ToolStatus(val labelAr: String) {
    PENDING_APPROVAL("بانتظار موافقتك"),
    RUNNING("جاري التنفيذ"),
    DONE("تم"),
    DENIED("مرفوض"),
    ERROR("خطأ")
}

enum class PlanStepStatus(val labelAr: String) {
    PENDING("قيد الانتظار"),
    IN_PROGRESS("جاري العمل"),
    DONE("مكتمل"),
    FAILED("فشل"),
    SKIPPED("متخطى")
}

data class PlanStep(
    val title: String,
    val status: PlanStepStatus = PlanStepStatus.PENDING
)

data class AskUserData(
    val callId: String,
    val question: String,
    val options: List<String>,
    val answered: String? = null
)

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mimeType: String,
    val isImage: Boolean,
    val sizeBytes: Long = 0,
    val textContent: String = "",
    val base64Data: String = ""
)

data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0
) {
    val totalTokens: Int get() = promptTokens + completionTokens
    operator fun plus(other: TokenUsage) = TokenUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens
    )
}

data class ToolCardData(
    val callId: String,
    val toolName: String,
    val titleAr: String,
    val argsPreview: String,
    val reasonAr: String,
    val riskLevel: RiskLevel,
    val status: ToolStatus,
    val output: String = "",
    val diffPreview: String = "",
    val backupId: String? = null,
    val durationMs: Long = 0L,
    val exitCode: Int? = null,
    val filePath: String? = null
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user", "assistant", "tool_card", "ask_user", "error", "subagent"
    val text: String,
    val reasoning: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val toolCard: ToolCardData? = null,
    val askUser: AskUserData? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val tokensUsed: Int = 0,
    val isStreaming: Boolean = false
)

// Full structured wire message persisted per session for true multi-turn tool memory
data class WireToolCall(
    val id: String,
    val name: String,
    val args: JSONObject,
    val thoughtSignature: String? = null
)

data class WireMessage(
    val role: String, // "user", "assistant", "tool"
    val text: String = "",
    val reasoning: String = "",
    val toolCalls: List<WireToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolResult: String? = null,
    val attachments: List<ChatAttachment> = emptyList()
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "محادثة جديدة",
    val updatedAt: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    val totalUsage: TokenUsage = TokenUsage(),
    val plan: List<PlanStep> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val wireHistory: List<WireMessage> = emptyList()
)

data class AuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val toolName: String,
    val summary: String,
    val riskLevel: RiskLevel,
    val status: String,
    val durationMs: Long = 0L,
    val outputPreview: String
)

data class MemoryEntry(
    val key: String,
    val value: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class FileBackupEntry(
    val id: String,
    val originalPath: String,
    val backupPath: String,
    val sizeBytes: Long,
    val timestamp: Long,
    val reason: String = ""
)

data class AgentSkill(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String,
    val prompt: String,
    val category: String = "عام",
    val iconKey: String = "bolt",
    val isBuiltIn: Boolean = false
)

val BUILT_IN_SKILLS = listOf(
    AgentSkill(
        id = "builtin_diag",
        title = "تشخيص الجهاز الشامل",
        description = "فحص كامل للعتاد، النواة، SELinux، الحرارة، الذاكرة، الوحدات، وآخر أخطاء service.log.",
        prompt = "قم بعمل خطة فحص شاملة لجهازي الآن: اجمع لقطة كاملة عبر `get_device_context`، وافحص استهلاك المعالج والذاكرة والتخزين ودرجة الحرارة، ثم أعطني تقريراً منظماً في جدول يوضح الحالة والتوصيات المهمة إن وجدت.",
        category = "تشخيص",
        iconKey = "health",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_crash",
        title = "تحليل الأعطال والـ ANR",
        description = "تحليل ذكي لسجلات Logcat و dmesg لرصد التطبيقات أو الوحدات المسببة للانهيار.",
        prompt = "استخدم `logcat_analyze` لتحليل آخر الأخطاء الحرجة والانهيارات (Fatal / Crash / ANR / tombstones)، وافحص أيضاً أخطاء النواة. لخّص لي السبب الجذري لكل مشكلة واقترح الحل الدقيق.",
        category = "تشخيص",
        iconKey = "bug",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_battery",
        title = "خطة تحسين البطارية الآمنة",
        description = "تحليل استهلاك الطاقة والتطبيقات النشطة واقتراح تحسينات عملية بدون كسر الإشعارات.",
        prompt = "افحص حالة البطارية ودرجة الحرارة وإحصائيات Doze والعمليات الأكثر استهلاكاً للطاقة حالياً، ثم اسألني إن كنت أفضّل وضعاً متوازناً أو أقصى توفير قبل أي تعديل، وقدّم لي خطة آمنة قابلة للتراجع.",
        category = "أداء",
        iconKey = "battery",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_modules",
        title = "تدقيق وحدات Magisk / KSU",
        description = "فحص الوحدات المثبّتة، سكربتات service.d، والتأكد من عدم وجود تعارض أو خطر Bootloop.",
        prompt = "استكشف `/data/adb/modules` و `/data/adb/service.d` و `/data/adb/post-fs-data.d`، اقرأ ملفات `module.prop` وسكربتات الإقلاع الموجودة، وابحث عن أي تعارضات أو أوامر خطرة أو أخطاء syntax باستخدام `sh -n`، ثم اعرض لي تقريراً كاملاً.",
        category = "روت",
        iconKey = "extension",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_research",
        title = "بحث تقني عميق على الويب",
        description = "بحث منظم من عدة مصادر عبر الوكيل الفرعي مع توثيق الروابط والحلول المجرّبة.",
        prompt = "أريدك أن تجري بحثاً تقنياً عميقاً وموثقاً بالمصادر حول الموضوع التالي: (اكتب موضوعك هنا). استخدم `web_search` و `fetch_webpage` للتحقق من أحدث المعلومات وتأكد من مطابقتها لإصدار الأندرويد على جهازي.",
        category = "بحث",
        iconKey = "search",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_script",
        title = "بناء سكربت روت احترافي",
        description = "توليد سكربت service.d أو أداة bash محمية بـ boot_count وفحص syntax تلقائي.",
        prompt = "أريد إنشاء سكربت Magisk/KSU آمن ومحمي ضد الـ Bootloop لتنفيذ المهمة التالية: (اكتب ما تريد). اسألني أولاً إن كان هناك أي تفصيل غامض عبر `ask_user`، ثم أنشئه باستخدام `create_boot_script` وتحقق منه فعلياً.",
        category = "تطوير",
        iconKey = "code",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_debloat",
        title = "تنظيف وتجميد التطبيقات",
        description = "عرض تطبيقات النظام الثقيلة واقتراح قائمة تجميد آمنة قابلة للاستعادة فوراً.",
        prompt = "استخدم `app_manager` لاستعراض التطبيقات المثبّتة والمعطّلة حالياً وحجم استهلاكها، واقترح عليّ قائمة تجميد (Disable فقط بدون حذف) آمنة لتحسين الأداء والبطارية دون التأثير على خدمات النظام أو Google أو الإشعارات، ولا تجمد أي تطبيق إلا بعد موافقتي.",
        category = "أداء",
        iconKey = "apps",
        isBuiltIn = true
    ),
    AgentSkill(
        id = "builtin_network",
        title = "فحص الشبكة والـ DNS",
        description = "اختبار الاتصال، DNS، البروكسي، سرعة الاستجابة، والمنافذ المفتوحة على الجهاز.",
        prompt = "افحص إعدادات الشبكة على جهازي (IP، الواجهة النشطة، DNS، Private DNS، اختبار ping/HTTPS، وأي قواعد iptables أو بروكسي غير طبيعية)، ثم لخّص النتائج وأي مشاكل في الاتصال أو التأخير.",
        category = "شبكة",
        iconKey = "network",
        isBuiltIn = true
    )
)

data class LlmResponse(
    val text: String,
    val reasoning: String = "",
    val toolCalls: List<WireToolCall>,
    val usage: TokenUsage = TokenUsage(),
    val error: String? = null
)

enum class AgentScreenTab(val titleAr: String) {
    CHAT("الوكيل"),
    SKILLS("المهارات"),
    TERMINAL("الطرفية"),
    SESSIONS("الجلسات"),
    SETTINGS("الإعدادات")
}
