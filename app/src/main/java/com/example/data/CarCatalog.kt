package com.example.data

import androidx.compose.ui.graphics.Color

enum class CarBodyStyle {
    SPORT_COUPE,
    SUPERCAR,
    EXECUTIVE_SEDAN,
    LUXURY_SUV,
    CYBER_EV,
    TESLA_ROADSTER_SPACEX
}

enum class EngineSoundProfile {
    TURBO_I6,
    V10_EXOTIC,
    V8_MUSCLE,
    HEAVY_V8,
    ELECTRIC_WHINE
}

data class CarSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val bodyStyle: CarBodyStyle,
    val soundProfile: EngineSoundProfile,
    val lengthMeters: Float,
    val widthMeters: Float,
    val maxSpeedKmh: Float,
    val acceleration: Float,        // m/s^2 peak low-gear thrust
    val brakeDecel: Float,          // m/s^2
    val gripLateral: Float,         // higher = tighter cornering
    val driftGrip: Float,           // lateral grip under handbrake
    val turnRate: Float,            // rad/s base steer rate
    val offroadRetention: Float,    // 0..1 speed retention on park grass
    val massKg: Float,
    val defaultPaintIndex: Int,
    val hasFlightThrusters: Boolean = false,
    // Normalized 0..1 UI stats
    val statSpeed: Float,
    val statAccel: Float,
    val statDrift: Float,
    val statWeight: Float
)

data class PaintFinish(
    val name: String,
    val primaryColor: Color,
    val highlightColor: Color,
    val darkShade: Color
)

object CarCatalog {
    val paints: List<PaintFinish> = listOf(
        PaintFinish("Обсидиан", Color(0xFF1E2430), Color(0xFF475569), Color(0xFF0C1018)),
        PaintFinish("Жемчуг", Color(0xFFE6ECF5), Color(0xFFFFFFFF), Color(0xFF94A3B8)),
        PaintFinish("Алый трек", Color(0xFFD92638), Color(0xFFFF6B7A), Color(0xFF7D0F1C)),
        PaintFinish("Ночной кобальт", Color(0xFF1D4ED8), Color(0xFF60A5FA), Color(0xFF102A7A)),
        PaintFinish("Изумруд", Color(0xFF059669), Color(0xFF34D399), Color(0xFF064E3B)),
        PaintFinish("Закатный оранж", Color(0xFFEA580C), Color(0xFFFB923C), Color(0xFF7C2D12)),
        PaintFinish("Титан", Color(0xFF64748B), Color(0xFFCBD5E1), Color(0xFF334155)),
        PaintFinish("Кибер-жёлтый", Color(0xFFEAB308), Color(0xFFFDE047), Color(0xFF854D0E))
    )

    val cars: List<CarSpec> = listOf(
        CarSpec(
            id = "apex_gtr",
            name = "Apex GT-R",
            subtitle = "Спорткупе • Идеальный баланс и дрифт",
            bodyStyle = CarBodyStyle.SPORT_COUPE,
            soundProfile = EngineSoundProfile.TURBO_I6,
            lengthMeters = 4.65f,
            widthMeters = 2.02f,
            maxSpeedKmh = 305f,
            acceleration = 18.5f,
            brakeDecel = 30f,
            gripLateral = 7.4f,
            driftGrip = 2.05f,
            turnRate = 2.75f,
            offroadRetention = 0.72f,
            massKg = 1520f,
            defaultPaintIndex = 6,
            statSpeed = 0.80f,
            statAccel = 0.78f,
            statDrift = 0.94f,
            statWeight = 0.68f
        ),
        CarSpec(
            id = "tesla_roadster_spacex",
            name = "Tesla Roadster SpaceX",
            subtitle = "SpaceX Rocket • Летает на баллонах со сжатым газом",
            bodyStyle = CarBodyStyle.TESLA_ROADSTER_SPACEX,
            soundProfile = EngineSoundProfile.ELECTRIC_WHINE,
            lengthMeters = 4.68f,
            widthMeters = 2.06f,
            maxSpeedKmh = 408f,
            acceleration = 28.5f,
            brakeDecel = 38f,
            gripLateral = 9.4f,
            driftGrip = 2.40f,
            turnRate = 3.05f,
            offroadRetention = 0.78f,
            massKg = 1480f,
            defaultPaintIndex = 2,
            hasFlightThrusters = true,
            statSpeed = 1.00f,
            statAccel = 1.00f,
            statDrift = 0.88f,
            statWeight = 0.64f
        ),
        CarSpec(
            id = "valkyrie_v10",
            name = "Valkyrie V10",
            subtitle = "Суперкар • Молниеносный разгон",
            bodyStyle = CarBodyStyle.SUPERCAR,
            soundProfile = EngineSoundProfile.V10_EXOTIC,
            lengthMeters = 4.78f,
            widthMeters = 2.14f,
            maxSpeedKmh = 352f,
            acceleration = 22.8f,
            brakeDecel = 35f,
            gripLateral = 8.9f,
            driftGrip = 2.45f,
            turnRate = 2.95f,
            offroadRetention = 0.62f,
            massKg = 1360f,
            defaultPaintIndex = 2,
            statSpeed = 0.90f,
            statAccel = 0.88f,
            statDrift = 0.84f,
            statWeight = 0.56f
        ),
        CarSpec(
            id = "urban_m5",
            name = "Urban M5",
            subtitle = "Бизнес-седан • Мощный V8 для города",
            bodyStyle = CarBodyStyle.EXECUTIVE_SEDAN,
            soundProfile = EngineSoundProfile.V8_MUSCLE,
            lengthMeters = 4.95f,
            widthMeters = 2.06f,
            maxSpeedKmh = 278f,
            acceleration = 16.5f,
            brakeDecel = 27f,
            gripLateral = 7.0f,
            driftGrip = 1.85f,
            turnRate = 2.55f,
            offroadRetention = 0.78f,
            massKg = 1840f,
            defaultPaintIndex = 3,
            statSpeed = 0.72f,
            statAccel = 0.70f,
            statDrift = 0.88f,
            statWeight = 0.82f
        ),
        CarSpec(
            id = "titan_g",
            name = "Titan G-Class",
            subtitle = "Внедорожник • Проезжает парки напролом",
            bodyStyle = CarBodyStyle.LUXURY_SUV,
            soundProfile = EngineSoundProfile.HEAVY_V8,
            lengthMeters = 5.08f,
            widthMeters = 2.24f,
            maxSpeedKmh = 232f,
            acceleration = 14.2f,
            brakeDecel = 24f,
            gripLateral = 6.2f,
            driftGrip = 2.5f,
            turnRate = 2.3f,
            offroadRetention = 0.96f,
            massKg = 2480f,
            defaultPaintIndex = 0,
            statSpeed = 0.60f,
            statAccel = 0.60f,
            statDrift = 0.62f,
            statWeight = 1.00f
        ),
        CarSpec(
            id = "volt_cyber",
            name = "Volt Cyber",
            subtitle = "Электрокар • Мгновенная тяга с места",
            bodyStyle = CarBodyStyle.CYBER_EV,
            soundProfile = EngineSoundProfile.ELECTRIC_WHINE,
            lengthMeters = 4.82f,
            widthMeters = 2.10f,
            maxSpeedKmh = 296f,
            acceleration = 21.5f,
            brakeDecel = 33f,
            gripLateral = 8.4f,
            driftGrip = 2.25f,
            turnRate = 2.85f,
            offroadRetention = 0.80f,
            massKg = 1920f,
            defaultPaintIndex = 1,
            statSpeed = 0.78f,
            statAccel = 0.90f,
            statDrift = 0.78f,
            statWeight = 0.85f
        )
    )

    fun byId(id: String): CarSpec = cars.firstOrNull { it.id == id } ?: cars.first()

    fun paintAt(index: Int): PaintFinish = paints[index.coerceIn(0, paints.lastIndex)]
}
