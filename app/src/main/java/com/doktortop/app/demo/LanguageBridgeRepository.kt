package com.doktortop.app.demo

import com.doktortop.app.data.SupportedLanguages

enum class BridgeCategory {
    ARRIVAL_CHECKIN,
    APPOINTMENT_CONFIRMATION,
    QUEUE_WAITING,
    DOCUMENTS_RECEPTION,
    ACCESSIBILITY_ASSISTANCE,
    DIRECTIONS_ENTRANCE,
    FOLLOWUP_LOGISTICS
}

data class BridgePhrase(
    val id: String,
    val category: BridgeCategory,
    val uz: String,
    val ru: String,
    val en: String,
    val es: String,
    val ar: String,
    val zhCn: String
) {
    fun textFor(lang: String): String = when (SupportedLanguages.normalize(lang)) {
        "uz" -> uz
        "ru" -> ru
        "es" -> es
        "ar" -> ar
        "zh-CN" -> zhCn
        else -> en
    }
}

data class BridgePresentationCard(
    val phraseId: String,
    val category: BridgeCategory,
    val patientLang: String,
    val clinicLang: String,
    val patientText: String,
    val clinicText: String,
    val disclaimer: String
)

/**
 * Feature 5 — DoctorTop Language Bridge.
 * 100% offline curated static 6-language clinic-logistics phrases (EN / UZ / RU / ES / AR / ZH-CN).
 * Organizational & reception logistics ONLY — zero clinical diagnosis or treatment translation.
 */
object LanguageBridgeRepository {
    const val DISCLAIMER = "Organizational & clinic logistics phrases only. Not medical translation or clinical advice."

    val phrases: List<BridgePhrase> = listOf(
        // 1. Arrival & Check-in
        BridgePhrase(
            "arr_1", BridgeCategory.ARRIVAL_CHECKIN,
            uz = "Assalomu alaykum, men DoctorTop orqali qabulga keldim.",
            ru = "Здравствуйте, я пришёл на приём через DoctorTop.",
            en = "Hello, I have arrived for my appointment via DoctorTop.",
            es = "Hola, he llegado para mi cita a través de DoctorTop.",
            ar = "مرحبًا، لقد وصلت لموعدي عبر DoctorTop.",
            zhCn = "您好，我通过 DoctorTop 预约前来就诊。"
        ),
        BridgePhrase(
            "arr_2", BridgeCategory.ARRIVAL_CHECKIN,
            uz = "Mana mening raqamli tashrif ruxsatnomam (Visit Pass) QR-kodi.",
            ru = "Вот мой QR-код цифрового пропуска на визит (Visit Pass).",
            en = "Here is my Digital Visit Pass QR code for check-in.",
            es = "Aquí está el código QR de mi Pase Digital de Visita para registrarme.",
            ar = "هذا هو رمز QR لتصريح الزيارة الرقمي الخاص بي لتسجيل الوصول.",
            zhCn = "这是我的电子就诊通行证二维码，用于签到。"
        ),
        BridgePhrase(
            "arr_3", BridgeCategory.ARRIVAL_CHECKIN,
            uz = "Ro‘yxatdan o‘tish uchun qaysi oynaga murojaat qilishim kerak?",
            ru = "К какому окну регистрации мне нужно подойти?",
            en = "Which reception desk should I go to for check-in?",
            es = "¿A qué mostrador de recepción debo acudir para registrarme?",
            ar = "إلى أي مكتب استقبال يجب أن أتوجه لتسجيل الوصول؟",
            zhCn = "我应该去哪个前台窗口办理签到？"
        ),

        // 2. Appointment Confirmation
        BridgePhrase(
            "conf_1", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Iltimos, mening tasdiqlangan qabul vaqtimni tekshirib bera olasizmi?",
            ru = "Пожалуйста, проверьте моё подтверждённое время приёма.",
            en = "Could you please verify my confirmed appointment window?",
            es = "¿Podría verificar mi horario de cita confirmado, por favor?",
            ar = "هل يمكنك التحقق من نافذة موعدي المؤكد من فضلك؟",
            zhCn = "请问可以帮我核对一下已确认的就诊时段吗？"
        ),
        BridgePhrase(
            "conf_2", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Mening qabulim boshqa vaqtga yoki shifokorga ko‘chirildi.",
            ru = "Мой приём был перенесён на другое время или к другому врачу.",
            en = "My appointment was rescheduled to an alternative slot or doctor.",
            es = "Mi cita fue reprogramada a otro horario o con otro médico.",
            ar = "تمت إعادة جدولة موعدي إلى وقت بديل أو طبيب آخر.",
            zhCn = "我的预约已改期至其他时段或其他医生。"
        ),
        BridgePhrase(
            "conf_3", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Bugun ushbu xizmat ishlayaptimi?",
            ru = "Эта услуга сегодня доступна?",
            en = "Is this specific service operating today?",
            es = "¿Este servicio específico está disponible hoy?",
            ar = "هل هذه الخدمة المحددة متاحة اليوم؟",
            zhCn = "这项服务今天正常开放吗？"
        ),

        // 3. Queue & Waiting
        BridgePhrase(
            "q_1", BridgeCategory.QUEUE_WAITING,
            uz = "Mening elektron navbat raqamimni ko‘rsata olasizmi?",
            ru = "Подскажите, пожалуйста, мой номер в электронной очереди.",
            en = "Could you show me my electronic queue ticket number?",
            es = "¿Podría indicarme mi número de turno electrónico?",
            ar = "هل يمكنك إطلاعي على رقم تذكرتي في الدور الإلكتروني؟",
            zhCn = "请问可以告诉我我的电子排队号吗？"
        ),
        BridgePhrase(
            "q_2", BridgeCategory.QUEUE_WAITING,
            uz = "Navbatim kelishiga oldimda nechta odam bor?",
            ru = "Сколько человек передо мной в очереди?",
            en = "How many people are ahead of me in the queue?",
            es = "¿Cuántas personas hay delante de mí en la fila?",
            ar = "كم عدد الأشخاص أمامي في الدور؟",
            zhCn = "请问我前面还有多少人在排队？"
        ),
        BridgePhrase(
            "q_3", BridgeCategory.QUEUE_WAITING,
            uz = "Qaysi kutish zalida kutishim kerak?",
            ru = "В какой зоне ожидания мне лучше подождать?",
            en = "Which waiting area should I wait in?",
            es = "¿En qué sala de espera debo esperar?",
            ar = "في أي منطقة انتظار يجب أن أنتظر؟",
            zhCn = "我应该在哪个候诊区等候？"
        ),

        // 4. Documents & Reception
        BridgePhrase(
            "doc_1", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "Mana mening shaxsni tasdiqlovchi hujjatim va yo‘llanmam.",
            ru = "Вот мой документ, удостоверяющий личность, и направление.",
            en = "Here is my photo ID and referral document.",
            es = "Aquí están mi documento de identidad y la orden de derivación.",
            ar = "تفضل بطاقة هويتي ووثيقة التحويل.",
            zhCn = "这是我的身份证件和转诊单。"
        ),
        BridgePhrase(
            "doc_2", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "Ro‘yxatdan o‘tish uchun yana qanday hujjat kerak?",
            ru = "Какие ещё документы нужны для оформления в регистратуре?",
            en = "What additional documents are required at reception?",
            es = "¿Qué otros documentos se necesitan en recepción?",
            ar = "ما هي المستندات الإضافية المطلوبة في الاستقبال؟",
            zhCn = "前台登记还需要什么其他文件吗？"
        ),
        BridgePhrase(
            "doc_3", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "To‘lov kvitansiyasi yoki qog‘oz nusxasini olsam bo‘ladimi?",
            ru = "Могу ли я получить квитанцию или печатную копию документов?",
            en = "May I receive a receipt or printed copy of the paperwork?",
            es = "¿Puedo recibir un recibo o una copia impresa de los documentos?",
            ar = "هل يمكنني الحصول على إيصال أو نسخة مطبوعة من الأوراق؟",
            zhCn = "请问可以给我一份收据或纸质单据复印件吗？"
        ),

        // 5. Accessibility Assistance
        BridgePhrase(
            "acc_1", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Iltimos, nogironlar aravachasi uchun kirish joyi yoki pandus qayerda?",
            ru = "Подскажите, где находится пандус или безбарьерный вход?",
            en = "Please show me where the wheelchair ramp or step-free entrance is.",
            es = "Por favor, indíqueme dónde está la rampa o entrada sin escalones.",
            ar = "من فضلك أرني مكان منحدر الكرسي المتحرك أو المدخل الخالي من الدرج.",
            zhCn = "请问无障碍坡道或无台阶入口在哪里？"
        ),
        BridgePhrase(
            "acc_2", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Lift qayerda joylashgan? Menga zinasiz yo‘l kerak.",
            ru = "Где находится лифт? Мне нужен проход без ступеней.",
            en = "Where is the elevator? I need step-free access.",
            es = "¿Dónde está el ascensor? Necesito acceso sin escalones.",
            ar = "أين المصعد؟ أحتاج إلى ممر خالٍ من الدرج.",
            zhCn = "请问电梯在哪里？我需要无障碍通道。"
        ),
        BridgePhrase(
            "acc_3", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Menga hamrohim bilan birga kirishda yordam kerak.",
            ru = "Мне нужна помощь для входа вместе с сопровождающим.",
            en = "I need assistance entering together with my companion.",
            es = "Necesito ayuda para entrar junto con mi acompañante.",
            ar = "أحتاج إلى مساعدة للدخول مع مرافقي.",
            zhCn = "我需要协助以便与陪同人员一起进入。"
        ),

        // 6. Directions Inside Clinic
        BridgePhrase(
            "dir_1", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Ushbu xona yoki diagnostika bo‘limiga qanday boraman?",
            ru = "Как пройти к этому кабинету или в диагностическое отделение?",
            en = "How do I get to this room or diagnostic department?",
            es = "¿Cómo llego a esta consulta o al departamento de diagnóstico?",
            ar = "كيف أصل إلى هذه الغرفة أو قسم التشخيص؟",
            zhCn = "请问这个诊室或检查科怎么走？"
        ),
        BridgePhrase(
            "dir_2", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Qulay hojatxona qayerda joylashgan?",
            ru = "Где находится доступный туалет?",
            en = "Where is the accessible restroom located?",
            es = "¿Dónde está ubicado el baño accesible?",
            ar = "أين يقع دورة المياه المهيأة لذوي الاحتياجات؟",
            zhCn = "请问无障碍洗手间在哪里？"
        ),
        BridgePhrase(
            "dir_3", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Asosiy kirish va avtomobil to‘xtash joyi qaysi tomonda?",
            ru = "В какой стороне главный вход и зона высадки пассажиров?",
            en = "Which way is the main entrance and drop-off point?",
            es = "¿Hacia dónde están la entrada principal y el punto de descenso?",
            ar = "في أي اتجاه يقع المدخل الرئيسي ونقطة التوقف؟",
            zhCn = "请问主入口和下车点在哪个方向？"
        ),

        // 7. Follow-up Logistics
        BridgePhrase(
            "fu_1", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Qog‘oz hujjatlarim yoki tahlil xulosamni qachon olib ketishim mumkin?",
            ru = "Когда я смогу забрать готовые документы или результаты в регистратуре?",
            en = "When can I collect my printed documents or lab paperwork from reception?",
            es = "¿Cuándo puedo recoger mis documentos impresos o papeles de laboratorio en recepción?",
            ar = "متى يمكنني استلام مستنداتي المطبوعة أو أوراق المختبر من الاستقبال؟",
            zhCn = "我什么时候可以在前台领取纸质单据或化验报告单？"
        ),
        BridgePhrase(
            "fu_2", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Keyingi nazorat qabuliga qanday yozilishim mumkin?",
            ru = "Как я могу записаться на следующий контрольный визит?",
            en = "How can I schedule my next follow-up appointment?",
            es = "¿Cómo puedo programar mi próxima cita de seguimiento?",
            ar = "كيف يمكنني حجز موعد المتابعة القادم؟",
            zhCn = "请问如何预约下次复诊？"
        ),
        BridgePhrase(
            "fu_3", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Keyingi tashrifda o‘zim bilan qaysi hujjatlarni olib kelishim kerak?",
            ru = "Какие документы нужно принести с собой на следующий визит?",
            en = "Which documents should I bring with me to the next visit?",
            es = "¿Qué documentos debo traer a la próxima visita?",
            ar = "ما المستندات التي يجب إحضارها معي في الزيارة القادمة؟",
            zhCn = "下次就诊需要携带哪些文件？"
        )
    )

    fun listCategories(): List<BridgeCategory> = BridgeCategory.entries

    fun search(category: BridgeCategory? = null, query: String = ""): List<BridgePhrase> {
        val q = query.trim().lowercase()
        return phrases.filter { p ->
            (category == null || p.category == category) &&
                (q.isBlank() ||
                    p.uz.lowercase().contains(q) ||
                    p.ru.lowercase().contains(q) ||
                    p.en.lowercase().contains(q) ||
                    p.es.lowercase().contains(q) ||
                    p.ar.lowercase().contains(q) ||
                    p.zhCn.lowercase().contains(q))
        }
    }

    fun buildPresentationCard(
        phrase: BridgePhrase,
        patientLang: String,
        clinicLang: String
    ): BridgePresentationCard = BridgePresentationCard(
        phraseId = phrase.id,
        category = phrase.category,
        patientLang = patientLang,
        clinicLang = clinicLang,
        patientText = phrase.textFor(patientLang),
        clinicText = phrase.textFor(clinicLang),
        disclaimer = DISCLAIMER
    )
}
