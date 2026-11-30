package com.example.game.gl

import com.example.data.CarBodyStyle
import com.example.game.sim.TrafficVehicleType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class WheelMount(
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val width: Float,
    val isFront: Boolean
)

/**
 * Multi-material high-detail sculpted 3D car model with separate meshes for metallic paint,
 * smoked reflective glass, matte carbon aero/trim/interior, chrome accents, and LED lights.
 */
data class DetailedCarModel(
    val bodyMesh: GlMesh,
    val glassMesh: GlMesh,
    val trimMesh: GlMesh,
    val chromeMesh: GlMesh,
    val headlightMesh: GlMesh,
    val taillightMesh: GlMesh,
    val reverseLightMesh: GlMesh,
    val wheels: List<WheelMount>,
    val exhaustX: Float,
    val exhaustZ: Float,
    val headlightX: Float,
    val headlightZ: Float
)

data class DetailedWheelMeshes(
    val tireMesh: GlMesh,
    val rimMesh: GlMesh,
    val hubMesh: GlMesh
)

/**
 * Procedurally sculpts high-poly, distinct 3D automotive models for every playable car
 * and AI traffic type using multi-section tapered lofts, flared wheel arches, cockpit interiors,
 * active spoilers, recessed grilles, side intakes, COPV tanks, and 10-spoke alloy wheels.
 */
object CarMeshBuilder {

    fun buildWheelMeshes(): DetailedWheelMeshes {
        // High-poly 24-segment performance tire with sidewall shoulder bevels
        val tire = MeshBuilder(4096).apply {
            addCylinderZ(0f, 0f, 0f, radius = 1.0f, widthZ = 0.94f, segments = 24)
            addCylinderZ(0f, 0f, 0f, radius = 0.95f, widthZ = 1.02f, segments = 24)
        }.build()

        // 10-spoke twin-blade metallic alloy rim + deep dish lip + internal brake rotor disc
        val rim = MeshBuilder(4096).apply {
            // Outer alloy barrel & inner ventilated brake disc
            addCylinderZ(0f, 0f, 0f, radius = 0.72f, widthZ = 1.03f, segments = 20)
            addCylinderZ(0f, 0f, 0f, radius = 0.54f, widthZ = 0.40f, segments = 16)
            for (s in 0 until 10) {
                val a = (s * 2.0 * PI / 10.0).toFloat()
                val c = cos(a); val sn = sin(a)
                val sx = c * 0.36f
                val sy = sn * 0.36f
                val px = -sn * 0.048f
                val py = c * 0.048f
                for (zFace in floatArrayOf(0.535f, -0.535f)) {
                    val flip = zFace > 0f
                    if (flip) {
                        addQuad(
                            -px, -py, zFace, 0f, 0f,
                            sx * 1.95f - px, sy * 1.95f - py, zFace, 1f, 0f,
                            sx * 1.95f + px, sy * 1.95f + py, zFace, 1f, 1f,
                            px, py, zFace, 0f, 1f
                        )
                    } else {
                        addQuad(
                            px, py, zFace, 0f, 1f,
                            sx * 1.95f + px, sy * 1.95f + py, zFace, 1f, 1f,
                            sx * 1.95f - px, sy * 1.95f - py, zFace, 1f, 0f,
                            -px, -py, zFace, 0f, 0f
                        )
                    }
                }
            }
        }.build()

        // Center wheel hub + oversized painted performance brake caliper
        val hub = MeshBuilder(1024).apply {
            addCylinderZ(0f, 0f, 0f, radius = 0.23f, widthZ = 1.09f, segments = 14)
            // 6-piston performance brake caliper block visible behind the spokes
            addBox(-0.34f, 0.22f, 0f, 0.22f, 0.34f, 0.88f)
        }.build()

        return DetailedWheelMeshes(tire, rim, hub)
    }

    fun buildPlayerCarModel(style: CarBodyStyle): DetailedCarModel {
        val body = MeshBuilder(6144)
        val glass = MeshBuilder(2048)
        val trim = MeshBuilder(4096)
        val chrome = MeshBuilder(2048)
        val headlights = MeshBuilder(1024)
        val taillights = MeshBuilder(1024)
        val reverseLights = MeshBuilder(512)

        val (wheelR, wheelW, frontX, rearX, trackZ) = when (style) {
            CarBodyStyle.SUPERCAR -> listOf(0.37f, 0.33f, 1.44f, -1.42f, 0.99f)
            CarBodyStyle.LUXURY_SUV -> listOf(0.45f, 0.35f, 1.56f, -1.52f, 1.03f)
            CarBodyStyle.EXECUTIVE_SEDAN -> listOf(0.36f, 0.28f, 1.50f, -1.48f, 0.95f)
            CarBodyStyle.CYBER_EV -> listOf(0.39f, 0.31f, 1.48f, -1.46f, 0.97f)
            CarBodyStyle.SPORT_COUPE -> listOf(0.37f, 0.30f, 1.40f, -1.38f, 0.94f)
            CarBodyStyle.TESLA_ROADSTER_SPACEX -> listOf(0.38f, 0.33f, 1.44f, -1.42f, 0.96f)
        }

        // Add 3D recessed wheel wells & cockpit interior (bucket seats, dashboard, steering wheel)
        addCockpitAndWheelWells(
            trim = trim,
            chrome = chrome,
            frontX = frontX,
            rearX = rearX,
            trackZ = trackZ,
            wheelR = wheelR,
            seatY = if (style == CarBodyStyle.LUXURY_SUV) 0.78f else 0.52f
        )

        when (style) {
            CarBodyStyle.SPORT_COUPE -> buildSculptedCoupe(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 4.65f, wid = 2.02f, bodyH = 0.78f, roofH = 1.28f,
                hasWing = true, wideSuper = false
            )
            CarBodyStyle.SUPERCAR -> buildSculptedCoupe(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 4.78f, wid = 2.16f, bodyH = 0.70f, roofH = 1.15f,
                hasWing = true, wideSuper = true
            )
            CarBodyStyle.EXECUTIVE_SEDAN -> buildSculptedSedan(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 4.95f, wid = 2.06f
            )
            CarBodyStyle.LUXURY_SUV -> buildSculptedSuv(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 5.05f, wid = 2.22f
            )
            CarBodyStyle.CYBER_EV -> buildSculptedCyberEv(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 4.82f, wid = 2.10f
            )
            CarBodyStyle.TESLA_ROADSTER_SPACEX -> buildTeslaRoadsterSpaceX(
                body, glass, trim, chrome, headlights, taillights, reverseLights,
                len = 4.72f, wid = 2.08f
            )
        }

        val wheels = listOf(
            WheelMount(frontX, wheelR, -trackZ, wheelR, wheelW, isFront = true),
            WheelMount(frontX, wheelR, trackZ, wheelR, wheelW, isFront = true),
            WheelMount(rearX, wheelR, -trackZ, wheelR, wheelW, isFront = false),
            WheelMount(rearX, wheelR, trackZ, wheelR, wheelW, isFront = false)
        )

        val halfL = when (style) {
            CarBodyStyle.SUPERCAR -> 2.39f
            CarBodyStyle.LUXURY_SUV -> 2.52f
            CarBodyStyle.EXECUTIVE_SEDAN -> 2.47f
            CarBodyStyle.CYBER_EV -> 2.41f
            CarBodyStyle.SPORT_COUPE -> 2.32f
            CarBodyStyle.TESLA_ROADSTER_SPACEX -> 2.36f
        }

        return DetailedCarModel(
            bodyMesh = body.build(),
            glassMesh = glass.build(),
            trimMesh = trim.build(),
            chromeMesh = chrome.build(),
            headlightMesh = headlights.build(),
            taillightMesh = taillights.build(),
            reverseLightMesh = reverseLights.build(),
            wheels = wheels,
            exhaustX = -halfL - 0.04f,
            exhaustZ = 0.52f,
            headlightX = halfL,
            headlightZ = 0.66f
        )
    }

    private fun addCockpitAndWheelWells(
        trim: MeshBuilder,
        chrome: MeshBuilder,
        frontX: Float,
        rearX: Float,
        trackZ: Float,
        wheelR: Float,
        seatY: Float
    ) {
        // Dark underbody & recessed wheel arch liners
        for (wx in floatArrayOf(frontX, rearX)) {
            for (side in floatArrayOf(-1f, 1f)) {
                trim.addBox(wx, wheelR + 0.05f, side * (trackZ - 0.14f), wheelR * 1.95f, wheelR * 1.35f, 0.26f)
            }
        }
        // Dual sculpted racing bucket seats + headrests + center tunnel + steering wheel
        for (side in floatArrayOf(-0.38f, 0.38f)) {
            trim.addBox(-0.14f, seatY, side, 0.44f, 0.14f, 0.44f)
            trim.addBox(-0.32f, seatY + 0.26f, side, 0.14f, 0.44f, 0.42f)
            chrome.addBox(-0.34f, seatY + 0.52f, side, 0.10f, 0.16f, 0.24f)
        }
        // Dashboard binnacle & yoke steering wheel
        trim.addBox(0.42f, seatY + 0.24f, 0f, 0.36f, 0.22f, 1.24f)
        chrome.addBox(0.24f, seatY + 0.28f, -0.38f, 0.08f, 0.22f, 0.28f)
    }

    fun buildTrafficModel(type: TrafficVehicleType): DetailedCarModel {
        val body = MeshBuilder(2048)
        val glass = MeshBuilder(1024)
        val trim = MeshBuilder(1024)
        val chrome = MeshBuilder(512)
        val headlights = MeshBuilder(256)
        val taillights = MeshBuilder(256)
        val reverseLights = MeshBuilder(128)

        val (len, wid, wheelR) = when (type) {
            TrafficVehicleType.VAN -> Triple(5.30f, 2.14f, 0.39f)
            TrafficVehicleType.SUV -> Triple(4.85f, 2.10f, 0.42f)
            TrafficVehicleType.POLICE -> Triple(4.80f, 2.02f, 0.36f)
            else -> Triple(4.55f, 1.94f, 0.35f)
        }

        if (type == TrafficVehicleType.VAN) {
            buildDeliveryVan(body, glass, trim, chrome, headlights, taillights, len, wid)
        } else if (type == TrafficVehicleType.SUV) {
            buildSculptedSuv(body, glass, trim, chrome, headlights, taillights, reverseLights, len, wid)
        } else {
            buildSculptedSedan(body, glass, trim, chrome, headlights, taillights, reverseLights, len, wid)
            if (type == TrafficVehicleType.TAXI) {
                headlights.addBox(0.05f, 1.48f, 0f, 0.28f, 0.16f, 0.56f)
            } else if (type == TrafficVehicleType.POLICE) {
                trim.addBox(0.08f, 1.44f, 0f, 0.24f, 0.07f, 1.10f)
            }
        }

        val halfW = wid * 0.47f
        val frontX = len * 0.30f
        val rearX = -len * 0.30f
        val wheels = listOf(
            WheelMount(frontX, wheelR, -halfW, wheelR, 0.26f, true),
            WheelMount(frontX, wheelR, halfW, wheelR, 0.26f, true),
            WheelMount(rearX, wheelR, -halfW, wheelR, 0.26f, false),
            WheelMount(rearX, wheelR, halfW, wheelR, 0.26f, false)
        )

        return DetailedCarModel(
            bodyMesh = body.build(),
            glassMesh = glass.build(),
            trimMesh = trim.build(),
            chromeMesh = chrome.build(),
            headlightMesh = headlights.build(),
            taillightMesh = taillights.build(),
            reverseLightMesh = reverseLights.build(),
            wheels = wheels,
            exhaustX = -len * 0.5f,
            exhaustZ = 0.48f,
            headlightX = len * 0.5f,
            headlightZ = wid * 0.34f
        )
    }

    private fun buildSculptedCoupe(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        reverseLights: MeshBuilder,
        len: Float,
        wid: Float,
        bodyH: Float,
        roofH: Float,
        hasWing: Boolean,
        wideSuper: Boolean
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.25f

        // 1. Multi-section lower sculpted fuselage
        body.addSculptedLoft(-hl, groundY + 0.08f, bodyH + 0.08f, hw * 0.90f, hw * 0.84f, -hl * 0.72f, groundY, bodyH + 0.15f, hw * 1.02f, hw * 0.95f, capStart = true)
        body.addSculptedLoft(-hl * 0.72f, groundY, bodyH + 0.15f, hw * 1.02f, hw * 0.95f, hl * 0.45f, groundY, bodyH + 0.04f, hw * 0.99f, hw * 0.92f)
        body.addSculptedLoft(hl * 0.45f, groundY, bodyH + 0.04f, hw * 0.99f, hw * 0.92f, hl * 0.88f, groundY, bodyH - 0.16f, hw * 0.94f, hw * 0.84f)
        body.addSculptedLoft(hl * 0.88f, groundY, bodyH - 0.16f, hw * 0.94f, hw * 0.84f, hl, groundY + 0.05f, bodyH - 0.28f, hw * 0.82f, hw * 0.74f, capEnd = true)

        // Sculpted hood power dome & dual carbon hood vents
        body.addSculptedLoft(hl * 0.35f, bodyH + 0.02f, bodyH + 0.11f, hw * 0.46f, hw * 0.36f, hl * 0.82f, bodyH - 0.14f, bodyH - 0.08f, hw * 0.34f, hw * 0.26f, capStart = true, capEnd = true)
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(hl * 0.58f, bodyH - 0.01f, side * hw * 0.46f, 0.46f, 0.04f, 0.18f)
            // Flared wheel-arch muscle shoulders & side intercooler air intakes
            body.addBox(hl * 0.61f, groundY + 0.26f, side * hw * 0.99f, 0.88f, 0.28f, 0.08f)
            body.addBox(-hl * 0.60f, groundY + 0.28f, side * hw * 1.01f, 0.94f, 0.32f, 0.09f)
            trim.addBox(-hl * 0.22f, groundY + 0.28f, side * hw * 0.98f, 0.56f, 0.24f, 0.08f)
        }

        // 2. Greenhouse cabin
        val cabRear = if (wideSuper) -hl * 0.66f else -hl * 0.56f
        val roofRear = if (wideSuper) -hl * 0.26f else -hl * 0.22f
        val roofFront = hl * 0.20f
        val cabFront = hl * 0.54f
        val cabW = hw * 0.76f
        val roofW = hw * 0.62f

        glass.addSculptedLoft(cabRear, bodyH + 0.09f, bodyH + 0.15f, cabW * 1.02f, cabW * 0.94f, roofRear, bodyH + 0.09f, roofH - 0.03f, cabW, roofW, capStart = true)
        glass.addSculptedLoft(roofRear, bodyH + 0.06f, roofH - 0.03f, cabW, roofW, roofFront, bodyH + 0.05f, roofH - 0.03f, cabW, roofW)
        glass.addSculptedLoft(roofFront, bodyH + 0.05f, roofH - 0.03f, cabW, roofW, cabFront, bodyH + 0.02f, bodyH + 0.06f, cabW * 1.02f, cabW * 0.94f, capEnd = true)

        body.addSculptedLoft(roofRear - 0.08f, roofH - 0.04f, roofH + 0.02f, roofW * 0.98f, roofW * 0.90f, roofFront + 0.06f, roofH - 0.04f, roofH + 0.02f, roofW * 0.98f, roofW * 0.90f, capStart = true, capEnd = true)

        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(hl * 0.32f, bodyH + 0.12f, side * (hw * 0.92f), 0.10f, 0.06f, 0.18f)
            body.addBox(hl * 0.30f, bodyH + 0.16f, side * (hw * 1.03f), 0.22f, 0.12f, 0.18f)
        }

        // 3. Matte carbon aero splitter, side skirts, canards, grille & rear diffuser
        trim.addBox(hl * 0.96f, groundY - 0.02f, 0f, 0.26f, 0.07f, wid * 0.94f)
        trim.addBox(hl * 0.99f, groundY + 0.16f, 0f, 0.08f, 0.22f, wid * 0.58f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.97f, len * 0.58f, 0.08f, 0.12f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.97f, len * 0.58f, 0.08f, 0.12f)
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.22f, 0.22f, wid * 0.80f)
        for (finZ in floatArrayOf(-0.42f, -0.22f, -0.07f, 0.07f, 0.22f, 0.42f)) {
            trim.addBox(-hl - 0.04f, groundY + 0.04f, finZ, 0.12f, 0.18f, 0.04f)
        }

        // Swan-neck Rear GT Wing Spoiler
        if (hasWing) {
            val wingY = bodyH + (if (wideSuper) 0.37f else 0.33f)
            val wingX = -hl + 0.18f
            trim.addBox(wingX, bodyH + 0.19f, -hw * 0.40f, 0.18f, 0.29f, 0.05f)
            trim.addBox(wingX, bodyH + 0.19f, hw * 0.40f, 0.18f, 0.29f, 0.05f)
            trim.addBox(wingX - 0.04f, wingY, 0f, 0.32f, 0.06f, wid * 0.95f)
            body.addBox(wingX - 0.04f, wingY, -hw * 0.95f, 0.36f, 0.20f, 0.04f)
            body.addBox(wingX - 0.04f, wingY, hw * 0.95f, 0.36f, 0.20f, 0.04f)
        }

        for (ez in floatArrayOf(-0.56f, -0.44f, 0.44f, 0.56f)) {
            chrome.addBox(-hl - 0.04f, groundY + 0.08f, ez, 0.15f, 0.10f, 0.10f)
        }
        chrome.addBox(hl + 0.01f, groundY + 0.24f, 0f, 0.04f, 0.04f, wid * 0.52f)

        // 4. Sculpted Dual-Element LED Headlights & Taillights
        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.95f, bodyH - 0.21f, side * hw * 0.66f, 0.24f, 0.10f, 0.40f)
            headlights.addBox(hl * 0.98f, bodyH - 0.27f, side * hw * 0.68f, 0.16f, 0.04f, 0.36f)
            taillights.addBox(-hl - 0.01f, bodyH - 0.02f, side * hw * 0.66f, 0.08f, 0.13f, 0.50f)
            reverseLights.addBox(-hl - 0.01f, bodyH - 0.02f, side * hw * 0.32f, 0.07f, 0.07f, 0.16f)
        }
        if (wideSuper) {
            taillights.addBox(-hl - 0.01f, bodyH - 0.02f, 0f, 0.07f, 0.06f, wid * 0.74f)
        }
    }

    private fun buildSculptedSedan(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        reverseLights: MeshBuilder,
        len: Float,
        wid: Float
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.28f
        val beltY = 0.88f
        val roofY = 1.40f

        body.addSculptedLoft(-hl, groundY + 0.08f, beltY, hw * 0.92f, hw * 0.88f, -hl * 0.76f, groundY, beltY + 0.04f, hw * 0.98f, hw * 0.94f, capStart = true)
        body.addSculptedLoft(-hl * 0.76f, groundY, beltY + 0.04f, hw * 0.98f, hw * 0.94f, hl * 0.56f, groundY, beltY + 0.02f, hw * 0.98f, hw * 0.94f)
        body.addSculptedLoft(hl * 0.56f, groundY, beltY + 0.02f, hw * 0.98f, hw * 0.94f, hl, groundY + 0.06f, beltY - 0.20f, hw * 0.88f, hw * 0.80f, capEnd = true)

        val cabW = hw * 0.82f
        val roofW = hw * 0.70f
        glass.addSculptedLoft(-hl * 0.58f, beltY, beltY + 0.06f, cabW, cabW * 0.96f, -hl * 0.30f, beltY, roofY - 0.03f, cabW, roofW, capStart = true)
        glass.addSculptedLoft(-hl * 0.30f, beltY, roofY - 0.03f, cabW, roofW, hl * 0.22f, beltY, roofY - 0.03f, cabW, roofW)
        glass.addSculptedLoft(hl * 0.22f, beltY, roofY - 0.03f, cabW, roofW, hl * 0.50f, beltY, beltY + 0.04f, cabW, cabW * 0.96f, capEnd = true)

        body.addSculptedLoft(-hl * 0.32f, roofY - 0.04f, roofY + 0.02f, roofW, roofW * 0.94f, hl * 0.24f, roofY - 0.04f, roofY + 0.02f, roofW, roofW * 0.94f, capStart = true, capEnd = true)
        for (side in floatArrayOf(-1f, 1f)) {
            body.addBox(hl * 0.34f, beltY + 0.14f, side * (hw * 1.02f), 0.18f, 0.12f, 0.18f)
            chrome.addBox(-0.10f, beltY - 0.04f, side * (hw * 0.99f), len * 0.42f, 0.03f, 0.03f)
        }

        // Carbon Trunk Lip Spoiler
        trim.addBox(-hl + 0.06f, beltY + 0.05f, 0f, 0.14f, 0.06f, wid * 0.82f)

        trim.addBox(hl + 0.01f, groundY + 0.24f, 0f, 0.06f, 0.26f, wid * 0.46f)
        chrome.addBox(hl + 0.02f, groundY + 0.24f, 0f, 0.04f, 0.28f, 0.05f)
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.16f, 0.18f, wid * 0.80f)
        for (ez in floatArrayOf(-0.58f, -0.46f, 0.46f, 0.58f)) {
            chrome.addBox(-hl - 0.03f, groundY + 0.08f, ez, 0.12f, 0.09f, 0.09f)
        }

        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.96f, beltY - 0.22f, side * hw * 0.68f, 0.18f, 0.12f, 0.38f)
            taillights.addBox(-hl - 0.01f, beltY - 0.10f, side * hw * 0.68f, 0.08f, 0.15f, 0.48f)
            reverseLights.addBox(-hl - 0.01f, beltY - 0.10f, side * hw * 0.34f, 0.07f, 0.07f, 0.16f)
        }
    }

    private fun buildSculptedSuv(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        reverseLights: MeshBuilder,
        len: Float,
        wid: Float
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.42f
        val beltY = 1.12f
        val roofY = 1.84f

        body.addSculptedLoft(-hl, groundY, beltY, hw * 0.96f, hw * 0.94f, hl * 0.52f, groundY, beltY, hw * 0.98f, hw * 0.95f, capStart = true)
        body.addSculptedLoft(hl * 0.52f, groundY, beltY, hw * 0.98f, hw * 0.95f, hl, groundY + 0.04f, beltY - 0.08f, hw * 0.92f, hw * 0.88f, capEnd = true)

        val cabW = hw * 0.88f
        val roofW = hw * 0.82f
        glass.addSculptedLoft(-hl * 0.90f, beltY, roofY - 0.05f, cabW, roofW, hl * 0.28f, beltY, roofY - 0.05f, cabW, roofW, capStart = true)
        glass.addSculptedLoft(hl * 0.28f, beltY, roofY - 0.05f, cabW, roofW, hl * 0.48f, beltY, beltY + 0.05f, cabW, cabW * 0.96f, capEnd = true)

        body.addBox(-hl * 0.32f, roofY - 0.01f, 0f, len * 0.62f, 0.08f, roofW * 1.94f)
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(-hl * 0.30f, roofY + 0.08f, side * roofW * 0.82f, len * 0.56f, 0.06f, 0.07f)
            body.addBox(hl * 0.36f, beltY + 0.18f, side * (hw * 1.04f), 0.18f, 0.16f, 0.20f)
            trim.addBox(hl * 0.62f, groundY + 0.24f, side * hw * 0.98f, 0.98f, 0.44f, 0.12f)
            trim.addBox(-hl * 0.60f, groundY + 0.24f, side * hw * 0.98f, 0.98f, 0.44f, 0.12f)
            // Side running boards & side-exit AMG exhaust pipes
            chrome.addBox(0f, groundY - 0.03f, side * hw * 0.99f, len * 0.46f, 0.05f, 0.12f)
        }
        trim.addBox(-hl - 0.14f, beltY - 0.08f, 0f, 0.26f, 0.72f, 0.72f)
        body.addBox(-hl - 0.26f, beltY - 0.08f, 0f, 0.06f, 0.58f, 0.58f)

        trim.addBox(hl + 0.04f, groundY + 0.32f, 0f, 0.12f, 0.44f, wid * 0.68f)
        chrome.addBox(hl + 0.06f, groundY + 0.42f, 0f, 0.06f, 0.06f, wid * 0.54f)
        chrome.addBox(hl + 0.06f, groundY + 0.26f, 0f, 0.06f, 0.06f, wid * 0.54f)

        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl + 0.02f, beltY - 0.22f, side * hw * 0.72f, 0.10f, 0.20f, 0.22f)
            taillights.addBox(-hl - 0.01f, beltY - 0.26f, side * hw * 0.76f, 0.08f, 0.24f, 0.26f)
            reverseLights.addBox(-hl - 0.01f, beltY - 0.44f, side * hw * 0.76f, 0.07f, 0.09f, 0.18f)
        }
    }

    private fun buildSculptedCyberEv(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        reverseLights: MeshBuilder,
        len: Float,
        wid: Float
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.28f
        val beltY = 0.86f
        val peakY = 1.38f

        body.addSculptedLoft(-hl, groundY + 0.10f, beltY + 0.14f, hw * 0.94f, hw * 0.88f, hl * 0.45f, groundY, beltY + 0.04f, hw * 1.00f, hw * 0.92f, capStart = true)
        body.addSculptedLoft(hl * 0.45f, groundY, beltY + 0.04f, hw * 1.00f, hw * 0.92f, hl, groundY + 0.08f, beltY - 0.24f, hw * 0.90f, hw * 0.84f, capEnd = true)

        val cabW = hw * 0.82f
        val apexW = hw * 0.64f
        glass.addSculptedLoft(-hl * 0.84f, beltY + 0.10f, beltY + 0.16f, cabW, cabW * 0.92f, 0.05f, beltY + 0.04f, peakY, cabW, apexW, capStart = true)
        glass.addSculptedLoft(0.05f, beltY + 0.04f, peakY, cabW, apexW, hl * 0.64f, beltY - 0.02f, beltY + 0.02f, cabW, cabW * 0.90f, capEnd = true)

        body.addBox(-hl * 0.10f, peakY - 0.02f, 0f, 0.50f, 0.06f, apexW * 1.9f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.96f, len * 0.84f, 0.09f, 0.10f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.96f, len * 0.84f, 0.09f, 0.10f)
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.18f, 0.22f, wid * 0.84f)
        chrome.addBox(hl * 0.98f, groundY + 0.08f, 0f, 0.06f, 0.05f, wid * 0.72f)

        headlights.addBox(hl + 0.01f, beltY - 0.24f, 0f, 0.08f, 0.09f, wid * 0.86f)
        taillights.addBox(-hl - 0.01f, beltY + 0.06f, 0f, 0.08f, 0.09f, wid * 0.88f)
        reverseLights.addBox(-hl - 0.01f, beltY - 0.05f, 0f, 0.06f, 0.06f, wid * 0.28f)
    }

    private fun buildDeliveryVan(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        len: Float,
        wid: Float
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.34f
        val roofY = 2.08f

        body.addSculptedLoft(-hl, groundY, roofY, hw * 0.96f, hw * 0.92f, hl * 0.48f, groundY, roofY, hw * 0.96f, hw * 0.92f, capStart = true)
        body.addSculptedLoft(hl * 0.48f, groundY, 1.16f, hw * 0.96f, hw * 0.92f, hl, groundY + 0.04f, 1.06f, hw * 0.90f, hw * 0.86f, capEnd = true)
        glass.addSculptedLoft(hl * 0.48f, 1.16f, roofY - 0.08f, hw * 0.90f, hw * 0.86f, hl * 0.86f, 1.08f, 1.16f, hw * 0.88f, hw * 0.84f, capEnd = true)

        trim.addBox(hl + 0.02f, groundY + 0.28f, 0f, 0.08f, 0.34f, wid * 0.64f)
        trim.addBox(-hl - 0.01f, groundY + 0.10f, 0f, 0.08f, 0.20f, wid * 0.94f)
        chrome.addBox(hl + 0.03f, groundY + 0.36f, 0f, 0.04f, 0.05f, wid * 0.50f)
        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl + 0.01f, 0.82f, side * hw * 0.72f, 0.08f, 0.16f, 0.26f)
            taillights.addBox(-hl - 0.01f, 0.96f, side * hw * 0.78f, 0.08f, 0.36f, 0.18f)
        }
    }

    /**
     * Showcase flagship model: 2nd-Gen Tesla Roadster SpaceX Package
     * Features sculpted widebody arches, aerodynamic flying buttresses, recessed rear propulsion bay
     * with twin carbon-overwrapped COPV high-pressure gas cylinders, chrome pressure regulators,
     * twin rear de Laval supersonic cold-gas thruster bells, 4 underside hover vectoring nozzles,
     * and deployed active carbon rear aero wing.
     */
    private fun buildTeslaRoadsterSpaceX(
        body: MeshBuilder,
        glass: MeshBuilder,
        trim: MeshBuilder,
        chrome: MeshBuilder,
        headlights: MeshBuilder,
        taillights: MeshBuilder,
        reverseLights: MeshBuilder,
        len: Float,
        wid: Float
    ) {
        val hl = len * 0.5f
        val hw = wid * 0.5f
        val groundY = 0.23f
        val beltY = 0.73f
        val roofY = 1.15f

        // 1. Ultra-sleek sculpted Roadster fuselage: low wedge nose, pinched waist, flared rear haunches
        body.addSculptedLoft(-hl, groundY + 0.10f, beltY + 0.12f, hw * 0.90f, hw * 0.84f, -hl * 0.68f, groundY, beltY + 0.16f, hw * 1.03f, hw * 0.95f, capStart = true)
        body.addSculptedLoft(-hl * 0.68f, groundY, beltY + 0.16f, hw * 1.03f, hw * 0.95f, hl * 0.42f, groundY, beltY + 0.03f, hw * 0.99f, hw * 0.91f)
        body.addSculptedLoft(hl * 0.42f, groundY, beltY + 0.03f, hw * 0.99f, hw * 0.91f, hl * 0.86f, groundY, beltY - 0.16f, hw * 0.94f, hw * 0.83f)
        body.addSculptedLoft(hl * 0.86f, groundY, beltY - 0.16f, hw * 0.94f, hw * 0.83f, hl, groundY + 0.04f, beltY - 0.28f, hw * 0.80f, hw * 0.70f, capEnd = true)

        // Sculpted front hood aero extractor channels & muscular fender crowns
        for (side in floatArrayOf(-1f, 1f)) {
            body.addSculptedLoft(
                hl * 0.32f, beltY + 0.01f, beltY + 0.08f, hw * 0.96f, hw * 0.86f,
                hl * 0.80f, beltY - 0.15f, beltY - 0.09f, hw * 0.88f, hw * 0.78f
            )
            trim.addBox(hl * 0.60f, beltY - 0.06f, side * hw * 0.36f, 0.52f, 0.04f, 0.18f)
            // Side door aero scallop channels behind front wheels
            trim.addBox(hl * 0.12f, groundY + 0.26f, side * hw * 0.98f, 1.15f, 0.22f, 0.07f)
            // Sculpted Rear Flying Buttresses framing the SpaceX COPV Propulsion Bay
            body.addSculptedLoft(
                -hl * 0.82f, beltY + 0.10f, beltY + 0.17f, hw * 0.88f, hw * 0.78f,
                -hl * 0.18f, beltY + 0.08f, roofY - 0.03f, hw * 0.76f, hw * 0.62f
            )
        }

        // 2. Panoramic tinted glass targa canopy & body-colored B-pillar roll hoop
        val cabW = hw * 0.78f
        val roofW = hw * 0.60f
        glass.addSculptedLoft(-hl * 0.56f, beltY + 0.11f, beltY + 0.16f, cabW, cabW * 0.92f, -hl * 0.16f, beltY + 0.08f, roofY - 0.02f, cabW * 0.96f, roofW, capStart = true)
        glass.addSculptedLoft(-hl * 0.16f, beltY + 0.06f, roofY - 0.02f, cabW * 0.96f, roofW, hl * 0.24f, beltY + 0.05f, roofY - 0.02f, cabW * 0.96f, roofW)
        glass.addSculptedLoft(hl * 0.24f, beltY + 0.05f, roofY - 0.02f, cabW * 0.96f, roofW, hl * 0.58f, beltY + 0.02f, beltY + 0.05f, cabW, cabW * 0.90f, capEnd = true)

        // Metallic Targa Roll Arch + sleek camera wing mirrors
        body.addSculptedLoft(-hl * 0.24f, roofY - 0.03f, roofY + 0.03f, roofW * 0.96f, roofW * 0.88f, -hl * 0.05f, roofY - 0.03f, roofY + 0.03f, roofW * 0.96f, roofW * 0.88f, capStart = true, capEnd = true)
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(hl * 0.34f, beltY + 0.11f, side * (hw * 0.97f), 0.18f, 0.05f, 0.16f)
            body.addBox(hl * 0.32f, beltY + 0.14f, side * (hw * 1.03f), 0.20f, 0.08f, 0.15f)
        }

        // 3. Carbon Fiber Front Splitter, Side Ground-Effect Blades & Multi-Fin Rear Diffuser
        trim.addBox(hl * 0.96f, groundY - 0.02f, 0f, 0.28f, 0.06f, wid * 0.94f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.98f, len * 0.62f, 0.07f, 0.12f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.98f, len * 0.62f, 0.07f, 0.12f)
        trim.addBox(-hl + 0.04f, groundY + 0.08f, 0f, 0.26f, 0.24f, wid * 0.86f)
        for (finZ in floatArrayOf(-0.56f, -0.36f, -0.16f, 0.16f, 0.36f, 0.56f)) {
            trim.addBox(-hl - 0.05f, groundY + 0.05f, finZ, 0.14f, 0.18f, 0.04f)
        }

        // Active Deployed Carbon-Fiber Rear Aero Wing
        val wingX = -hl + 0.16f
        val wingY = beltY + 0.26f
        trim.addBox(wingX, beltY + 0.16f, -0.46f, 0.14f, 0.18f, 0.05f)
        trim.addBox(wingX, beltY + 0.16f, 0.46f, 0.14f, 0.18f, 0.05f)
        trim.addBox(wingX - 0.03f, wingY, 0f, 0.24f, 0.05f, wid * 0.84f)

        // 4. Visible SpaceX COPV Pressurized Cold-Gas Cylinders + Manifold Piping + De Laval Rocket Nozzles!
        // Recessed carbon propulsion bay floor
        trim.addBox(-hl * 0.62f, beltY + 0.06f, 0f, 0.92f, 0.08f, 0.96f)
        // Cross-manifold high-pressure chrome pipe
        chrome.addCylinderZ(-hl * 0.80f, beltY + 0.18f, 0f, radius = 0.045f, widthZ = 0.72f, segments = 10)

        for (side in floatArrayOf(-1f, 1f)) {
            val tz = side * 0.32f
            // Twin Composite Overwrapped Pressure Vessel (COPV) cylinders with carbon mounting straps
            chrome.addBox(-hl * 0.60f, beltY + 0.17f, tz, 0.78f, 0.22f, 0.24f)
            trim.addBox(-hl * 0.72f, beltY + 0.17f, tz, 0.11f, 0.25f, 0.27f)
            trim.addBox(-hl * 0.48f, beltY + 0.17f, tz, 0.11f, 0.25f, 0.27f)
            // Chrome regulator dome valve
            chrome.addBox(-hl * 0.90f, beltY + 0.17f, tz, 0.14f, 0.14f, 0.14f)

            // Twin SpaceX Cold-Gas Rocket Thruster Bells behind rear license-plate bay
            trim.addBox(-hl - 0.03f, groundY + 0.27f, tz, 0.20f, 0.20f, 0.22f)
            chrome.addBox(-hl - 0.10f, groundY + 0.27f, tz, 0.12f, 0.15f, 0.17f)
            // Glowing inner thruster throat accent
            headlights.addBox(-hl - 0.13f, groundY + 0.27f, tz, 0.05f, 0.09f, 0.09f)

            // 4 Underside Perimeter Attitude & Hover Thruster Bells
            for (hx in floatArrayOf(hl * 0.52f, -hl * 0.52f)) {
                trim.addBox(hx, groundY - 0.03f, side * 0.76f, 0.24f, 0.10f, 0.24f)
                chrome.addBox(hx, groundY - 0.07f, side * 0.76f, 0.16f, 0.05f, 0.16f)
            }
        }

        // 5. Razor LED Matrix Headlights & Continuous SpaceX Rear Laser Light Blade
        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.94f, beltY - 0.19f, side * hw * 0.66f, 0.28f, 0.07f, 0.44f)
            headlights.addBox(hl * 0.97f, groundY + 0.10f, side * hw * 0.72f, 0.14f, 0.04f, 0.34f)
            taillights.addBox(-hl - 0.01f, beltY + 0.04f, side * hw * 0.64f, 0.08f, 0.08f, 0.50f)
            reverseLights.addBox(-hl - 0.01f, beltY - 0.06f, side * hw * 0.26f, 0.06f, 0.05f, 0.16f)
        }
        taillights.addBox(-hl - 0.01f, beltY + 0.04f, 0f, 0.07f, 0.05f, wid * 0.74f)
    }
}
