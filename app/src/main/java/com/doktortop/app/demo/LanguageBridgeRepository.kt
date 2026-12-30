package com.doktortop.app.demo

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
    val en: String
) {
    fun textFor(lang: String): String = when (lang.lowercase()) {
        "uz" -> uz
        "ru" -> ru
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
 * 100% offline curated static trilingual clinic-logistics phrases (UZ / RU / EN).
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
            en = "Hello, I have arrived for my appointment via DoctorTop."
        ),
        BridgePhrase(
            "arr_2", BridgeCategory.ARRIVAL_CHECKIN,
            uz = "Mana mening raqamli tashrif ruxsatnomam (Visit Pass) QR-kodi.",
            ru = "Вот мой QR-код цифрового пропуска на визит (Visit Pass).",
            en = "Here is my Digital Visit Pass QR code for check-in."
        ),
        BridgePhrase(
            "arr_3", BridgeCategory.ARRIVAL_CHECKIN,
            uz = "Ro‘yxatdan o‘tish uchun qaysi oynaga murojaat qilishim kerak?",
            ru = "К какому окну регистрации мне нужно подойти?",
            en = "Which reception desk should I go to for check-in?"
        ),

        // 2. Appointment Confirmation
        BridgePhrase(
            "conf_1", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Iltimos, mening tasdiqlangan qabul vaqtimni tekshirib bera olasizmi?",
            ru = "Пожалуйста, проверьте моё подтверждённое время приёма.",
            en = "Could you please verify my confirmed appointment window?"
        ),
        BridgePhrase(
            "conf_2", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Mening qabulim boshqa vaqtga yoki shifokorga ko‘chirildi.",
            ru = "Мой приём был перенесён на другое время или к другому врачу.",
            en = "My appointment was rescheduled to an alternative slot or doctor."
        ),
        BridgePhrase(
            "conf_3", BridgeCategory.APPOINTMENT_CONFIRMATION,
            uz = "Bugun ushbu xizmat ishlayaptimi?",
            ru = "Эта услуга сегодня доступна?",
            en = "Is this specific service operating today?"
        ),

        // 3. Queue & Waiting
        BridgePhrase(
            "q_1", BridgeCategory.QUEUE_WAITING,
            uz = "Mening elektron navbat raqamimni ko‘rsata olasizmi?",
            ru = "Подскажите, пожалуйста, мой номер в электронной очереди.",
            en = "Could you show me my electronic queue ticket number?"
        ),
        BridgePhrase(
            "q_2", BridgeCategory.QUEUE_WAITING,
            uz = "Navbatim kelishiga oldimda nechta odam bor?",
            ru = "Сколько человек передо мной в очереди?",
            en = "How many people are ahead of me in the queue?"
        ),
        BridgePhrase(
            "q_3", BridgeCategory.QUEUE_WAITING,
            uz = "Qaysi kutish zalida kutishim kerak?",
            ru = "В какой зоне ожидания мне лучше подождать?",
            en = "Which waiting area should I wait in?"
        ),

        // 4. Documents & Reception
        BridgePhrase(
            "doc_1", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "Mana mening shaxsni tasdiqlovchi hujjatim va yo‘llanmam.",
            ru = "Вот мой документ, удостоверяющий личность, и направление.",
            en = "Here is my photo ID and referral document."
        ),
        BridgePhrase(
            "doc_2", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "Ro‘yxatdan o‘tish uchun yana qanday hujjat kerak?",
            ru = "Какие ещё документы нужны для оформления в регистратуре?",
            en = "What additional documents are required at reception?"
        ),
        BridgePhrase(
            "doc_3", BridgeCategory.DOCUMENTS_RECEPTION,
            uz = "To‘lov kvitansiyasi yoki qog‘oz nusxasini olsam bo‘ladimi?",
            ru = "Могу ли я получить квитанцию или печатную копию документов?",
            en = "May I receive a receipt or printed copy of the paperwork?"
        ),

        // 5. Accessibility Assistance
        BridgePhrase(
            "acc_1", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Iltimos, nogironlar aravachasi uchun kirish joyi yoki pandus qayerda?",
            ru = "Подскажите, где находится пандус или безбарьерный вход?",
            en = "Please show me where the wheelchair ramp or step-free entrance is."
        ),
        BridgePhrase(
            "acc_2", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Lift qayerda joylashgan? Menga zinasiz yo‘l kerak.",
            ru = "Где находится лифт? Мне нужен проход без ступеней.",
            en = "Where is the elevator? I need step-free access."
        ),
        BridgePhrase(
            "acc_3", BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            uz = "Menga hamrohim bilan birga kirishda yordam kerak.",
            ru = "Мне нужна помощь для входа вместе с сопровождающим.",
            en = "I need assistance entering together with my companion."
        ),

        // 6. Directions Inside Clinic
        BridgePhrase(
            "dir_1", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Ushbu xona yoki diagnostika bo‘limiga qanday boraman?",
            ru = "Как пройти к этому кабинету или в диагностическое отделение?",
            en = "How do I get to this room or diagnostic department?"
        ),
        BridgePhrase(
            "dir_2", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Qulay hojatxona qayerda joylashgan?",
            ru = "Где находится доступный туалет?",
            en = "Where is the accessible restroom located?"
        ),
        BridgePhrase(
            "dir_3", BridgeCategory.DIRECTIONS_ENTRANCE,
            uz = "Asosiy kirish va avtomobil to‘xtash joyi qaysi tomonda?",
            ru = "В какой стороне главный вход и зона высадки пассажиров?",
            en = "Which way is the main entrance and drop-off point?"
        ),

        // 7. Follow-up Logistics
        BridgePhrase(
            "fu_1", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Qog‘oz hujjatlarim yoki tahlil xulosamni qachon olib ketishim mumkin?",
            ru = "Когда я смогу забрать готовые документы или результаты в регистратуре?",
            en = "When can I collect my printed documents or lab paperwork from reception?"
        ),
        BridgePhrase(
            "fu_2", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Keyingi nazorat qabuliga qanday yozilishim mumkin?",
            ru = "Как я могу записаться на следующий контрольный визит?",
            en = "How can I schedule my next follow-up appointment?"
        ),
        BridgePhrase(
            "fu_3", BridgeCategory.FOLLOWUP_LOGISTICS,
            uz = "Keyingi tashrifda o‘zim bilan qaysi hujjatlarni olib kelishim kerak?",
            ru = "Какие документы нужно принести с собой на следующий визит?",
            en = "Which documents should I bring with me to the next visit?"
        )
    )

    fun listCategories(): List<BridgeCategory> = BridgeCategory.entries

    fun search(category: BridgeCategory? = null, query: String = ""): List<BridgePhrase> {
        val q = query.trim().lowercase()
        return phrases.filter { p ->
            (category == null || p.category == category) &&
                (q.isBlank() || p.uz.lowercase().contains(q) || p.ru.lowercase().contains(q) || p.en.lowercase().contains(q))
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
