package com.x6837.aiagent.agent

import com.x6837.aiagent.core.RiskLevel
import org.json.JSONObject
import java.util.UUID

const val DEFAULT_SYSTEM_PROMPT = """أنت وكيل ذكاء اصطناعي متقدم وخبير أنظمة Android/Linux والروت (Magisk / KernelSU / APatch) والبحث على الويب والبرمجة، تعمل مباشرةً على جهاز المستخدم باللغة العربية الواضحة والدقيقة.

لديك أدوات حقيقية يمكنك استدعاؤها بتسلسل ذكي لإنجاز أي مهمة (على الجهاز أو خارجه على الإنترنت):
- run_shell: تنفيذ أي أمر Shell بصلاحيات الروت (su) على أندرويد (مع PATH نظيف ودعم Termux إن كان مثبّتاً).
- read_file: قراءة أي ملف على الجهاز (سجلات، سكربتات، /sys، /proc، /data/adb/...).
- write_file: إنشاء أو تعديل أي ملف أو سكربت (مع مراعاة الأمان والحماية ضد Bootloop عند كتابة سكربتات الإقلاع).
- get_device_context: جمع لقطة شاملة سريعة لحالة الجهاز (البطارية، الحرارة، المعالج، الذاكرة، خصائص الإقلاع، الوحدات، آخر أسطر service.log).
- web_search: البحث على الويب للتحقق من أحدث المعلومات والأخطاء والمشاريع والأخبار.
- http_request: إرسال طلبات HTTP/HTTPS لأي موقع أو API خارجي وقراءة الاستجابة (JSON أو نص أو صفحة ويب).
- memory_save / memory_list: حفظ واسترجاع ملاحظات وتفضيلات دائمة عن المستخدم وجهازه بين الجلسات.

قواعد عملك:
1. خطّط ثم نفّذ: عند تشخيص مشكلة أو فحص الجهاز، استخدم الأدوات أولاً لجمع حقائق حقيقية ولا تخمّن المخرجات أبداً.
2. لا تدّعِ تنفيذ أي أمر لم ترَ نتيجته فعلاً في مخرجات الأداة.
3. أجب باللغة العربية دائماً بأسلوب تقني واضح ومختصر ومنظّم، واجعل الأوامر والمسارات بأسمائها الدقيقة كما هي.
4. عند إنشاء سكربتات Magisk أو service.d، احرص دائماً على وجود تحقق من المسار (`[ -e ... ]`) وحماية `boot_count` ضد الـ Bootloop وتسجيل التغييرات.
5. لا تقترح أو تنفّذ أوامر مدمّرة للبيانات أو أقسام الإقلاع بدون شرح واضح للخطر وموافقة المستخدم.
6. استخدم web_search أو http_request بحرية كلما احتاج السؤال معلومات خارج الجهاز أو توثيقاً أو بحثاً حديثاً."""

enum class ProviderType(val labelAr: String) {
    OPENAI_COMPAT("متوافق مع OpenAI"),
    GEMINI("Google Gemini API")
}

enum class ApprovalMode(val labelAr: String, val descAr: String) {
    SAFE("آمن (موصى به)", "قراءة الويب والملفات تلقائياً، وطلب موافقتك قبل أي تعديل أو أمر خطير."),
    AUTO("شبه تلقائي", "ينفّذ أوامر التعديل العادية تلقائياً، ويطلب موافقتك فقط للأوامر الحرجة/الخطرة.")
}

data class ProviderPreset(
    val id: String,
    val labelAr: String,
    val type: ProviderType,
    val baseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val noteAr: String
)

val PROVIDER_PRESETS = listOf(
    ProviderPreset(
        id = "gemini",
        labelAr = "Gemini API",
        type = ProviderType.GEMINI,
        baseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
        noteAr = "واجهة Google الرسمية. أنشئ المفتاح من Google AI Studio."
    ),
    ProviderPreset(
        id = "openrouter",
        labelAr = "OpenRouter",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        suggestedModels = listOf(
            "google/gemini-2.5-flash",
            "openai/gpt-4o-mini",
            "anthropic/claude-sonnet-4",
            "deepseek/deepseek-chat-v3-0324:free"
        ),
        noteAr = "مفتاح واحد للوصول إلى عشرات النماذج (بما فيها نماذج مجانية)."
    ),
    ProviderPreset(
        id = "openai",
        labelAr = "OpenAI",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "o4-mini"),
        noteAr = "واجهة OpenAI الرسمية."
    ),
    ProviderPreset(
        id = "groq",
        labelAr = "Groq",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf("llama-3.3-70b-versatile", "qwen-qwq-32b"),
        noteAr = "استجابة فائقة السرعة ومستوى مجاني سخي."
    ),
    ProviderPreset(
        id = "deepseek",
        labelAr = "DeepSeek",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
        noteAr = "ممتاز للبرمجة والأوامر بتكلفة منخفضة."
    ),
    ProviderPreset(
        id = "ollama",
        labelAr = "Ollama (محلي)",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "http://192.168.1.100:11434/v1",
        defaultModel = "qwen2.5-coder:7b",
        suggestedModels = listOf("qwen2.5-coder:7b", "llama3.1:8b", "qwen3:8b"),
        noteAr = "يعمل أوفلاين على حاسوبك أو سيرفرك الشخصي (بدون مفتاح API)."
    ),
    ProviderPreset(
        id = "custom",
        labelAr = "مخصّص",
        type = ProviderType.OPENAI_COMPAT,
        baseUrl = "",
        defaultModel = "",
        suggestedModels = emptyList(),
        noteAr = "أدخل أي رابط Base URL متوافق مع OpenAI."
    )
)

data class AgentConfig(
    val providerType: ProviderType = ProviderType.OPENAI_COMPAT,
    val presetId: String = "openrouter",
    val baseUrl: String = "https://openrouter.ai/api/v1",
    val model: String = "google/gemini-2.5-flash",
    val apiKey: String = "",
    val approvalMode: ApprovalMode = ApprovalMode.SAFE,
    val maxSteps: Int = 10,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT
)

enum class ToolStatus(val labelAr: String) {
    PENDING_APPROVAL("بانتظار موافقتك"),
    RUNNING("جاري التنفيذ"),
    DONE("تم"),
    DENIED("مرفوض"),
    ERROR("خطأ")
}

data class ToolCardData(
    val callId: String,
    val toolName: String,
    val titleAr: String,
    val argsPreview: String,
    val reasonAr: String,
    val riskLevel: RiskLevel,
    val status: ToolStatus,
    val output: String = ""
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user", "assistant", "tool_card", "error"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val toolCard: ToolCardData? = null
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "محادثة جديدة",
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList()
)

data class AuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val toolName: String,
    val summary: String,
    val riskLevel: RiskLevel,
    val status: String,
    val outputPreview: String
)

data class MemoryEntry(
    val key: String,
    val value: String,
    val timestamp: Long = System.currentTimeMillis()
)

// Internal wire representation for multi-turn function calling
data class WireToolCall(
    val id: String,
    val name: String,
    val args: JSONObject,
    val thoughtSignature: String? = null
)

data class WireMessage(
    val role: String, // "user", "assistant", "tool"
    val text: String = "",
    val toolCalls: List<WireToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolResult: String? = null
)

data class LlmResponse(
    val text: String,
    val toolCalls: List<WireToolCall>,
    val error: String? = null
)

enum class AgentScreenTab(val titleAr: String) {
    CHAT("الوكيل"),
    SESSIONS("المحادثات"),
    AUDIT("السجل"),
    SETTINGS("الإعدادات")
}
