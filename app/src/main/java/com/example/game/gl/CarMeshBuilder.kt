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
 * Multi-material sculpted 3D car model with separate meshes for metallic paint,
 * smoked reflective glass, matte black aero/trim, chrome accents, and LED lights.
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
 * Procedurally sculpts realistic, distinct 3D automotive models for every playable car
 * and AI traffic type using multi-section tapered lofts, flared wheel arches, spoilers,
 * recessed grilles, mirrors, exhausts, and multi-spoke alloy wheels.
 */
object CarMeshBuilder {

    fun buildWheelMeshes(): DetailedWheelMeshes {
        // Unit radius = 1.0, unit width = 1.0 along Z (scaled per car at draw time)
        val tire = MeshBuilder(2048).apply {
            addCylinderZ(0f, 0f, 0f, radius = 1.0f, widthZ = 1.0f, segments = 16)
        }.build()

        // 5-spoke metallic alloy rim slightly proud of tire faces
        val rim = MeshBuilder(2048).apply {
            addCylinderZ(0f, 0f, 0f, radius = 0.66f, widthZ = 1.03f, segments = 14)
            for (s in 0 until 5) {
                val a = (s * 2.0 * PI / 5.0).toFloat()
                val c = cos(a); val sn = sin(a)
                // Spoke bar radiating from hub to rim barrel
                val sx = c * 0.34f
                val sy = sn * 0.34f
                val px = -sn * 0.08f
                val py = c * 0.08f
                for (zFace in floatArrayOf(0.535f, -0.535f)) {
                    val flip = zFace > 0f
                    if (flip) {
                        addQuad(
                            -px, -py, zFace, 0f, 0f,
                            sx * 1.9f - px, sy * 1.9f - py, zFace, 1f, 0f,
                            sx * 1.9f + px, sy * 1.9f + py, zFace, 1f, 1f,
                            px, py, zFace, 0f, 1f
                        )
                    } else {
                        addQuad(
                            px, py, zFace, 0f, 1f,
                            sx * 1.9f + px, sy * 1.9f + py, zFace, 1f, 1f,
                            sx * 1.9f - px, sy * 1.9f - py, zFace, 1f, 0f,
                            -px, -py, zFace, 0f, 0f
                        )
                    }
                }
            }
        }.build()

        val hub = MeshBuilder(512).apply {
            addCylinderZ(0f, 0f, 0f, radius = 0.24f, widthZ = 1.09f, segments = 10)
        }.build()

        return DetailedWheelMeshes(tire, rim, hub)
    }

    fun buildPlayerCarModel(style: CarBodyStyle): DetailedCarModel {
        val body = MeshBuilder(4096)
        val glass = MeshBuilder(1536)
        val trim = MeshBuilder(2048)
        val chrome = MeshBuilder(1024)
        val headlights = MeshBuilder(512)
        val taillights = MeshBuilder(512)
        val reverseLights = MeshBuilder(256)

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
                len = 4.68f, wid = 2.06f
            )
        }

        val (wheelR, wheelW, frontX, rearX, trackZ) = when (style) {
            CarBodyStyle.SUPERCAR -> listOf(0.37f, 0.32f, 1.44f, -1.42f, 0.98f)
            CarBodyStyle.LUXURY_SUV -> listOf(0.45f, 0.34f, 1.56f, -1.52f, 1.02f)
            CarBodyStyle.EXECUTIVE_SEDAN -> listOf(0.36f, 0.27f, 1.50f, -1.48f, 0.94f)
            CarBodyStyle.CYBER_EV -> listOf(0.39f, 0.30f, 1.48f, -1.46f, 0.96f)
            CarBodyStyle.SPORT_COUPE -> listOf(0.37f, 0.29f, 1.40f, -1.38f, 0.93f)
            CarBodyStyle.TESLA_ROADSTER_SPACEX -> listOf(0.37f, 0.31f, 1.43f, -1.41f, 0.95f)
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
            CarBodyStyle.TESLA_ROADSTER_SPACEX -> 2.34f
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
                // Illuminated Taxi roof sign
                headlights.addBox(0.05f, 1.48f, 0f, 0.28f, 0.16f, 0.56f)
            } else if (type == TrafficVehicleType.POLICE) {
                // Roof lightbar base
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
        val groundY = 0.26f

        // 1. Lower sculpted chassis sections from rear bumper (-hl) to nose (+hl)
        // Rear bumper to rear haunches
        body.addSculptedLoft(-hl, groundY + 0.08f, bodyH + 0.08f, hw * 0.90f, hw * 0.84f, -hl * 0.72f, groundY, bodyH + 0.14f, hw * 1.00f, hw * 0.94f, capStart = true)
        // Mid widebody waist (muscular fender flares)
        body.addSculptedLoft(-hl * 0.72f, groundY, bodyH + 0.14f, hw * 1.00f, hw * 0.94f, hl * 0.45f, groundY, bodyH + 0.04f, hw * 0.98f, hw * 0.92f)
        // Sloped aerodynamic hood
        body.addSculptedLoft(hl * 0.45f, groundY, bodyH + 0.04f, hw * 0.98f, hw * 0.92f, hl * 0.88f, groundY, bodyH - 0.16f, hw * 0.94f, hw * 0.84f)
        // Aggressive front nose cone
        body.addSculptedLoft(hl * 0.88f, groundY, bodyH - 0.16f, hw * 0.94f, hw * 0.84f, hl, groundY + 0.05f, bodyH - 0.28f, hw * 0.82f, hw * 0.74f, capEnd = true)

        // Sculpted hood power bulge
        body.addSculptedLoft(hl * 0.35f, bodyH + 0.02f, bodyH + 0.10f, hw * 0.46f, hw * 0.36f, hl * 0.82f, bodyH - 0.14f, bodyH - 0.08f, hw * 0.34f, hw * 0.26f, capStart = true, capEnd = true)

        // 2. Greenhouse cabin (glass inner shell + painted roof crown & pillars)
        val cabRear = if (wideSuper) -hl * 0.66f else -hl * 0.56f
        val roofRear = if (wideSuper) -hl * 0.26f else -hl * 0.22f
        val roofFront = hl * 0.20f
        val cabFront = hl * 0.54f
        val cabW = hw * 0.76f
        val roofW = hw * 0.62f

        // Fastback rear glass slope
        glass.addSculptedLoft(cabRear, bodyH + 0.09f, bodyH + 0.15f, cabW * 1.02f, cabW * 0.94f, roofRear, bodyH + 0.09f, roofH - 0.03f, cabW, roofW, capStart = true)
        // Side cabin greenhouse
        glass.addSculptedLoft(roofRear, bodyH + 0.06f, roofH - 0.03f, cabW, roofW, roofFront, bodyH + 0.05f, roofH - 0.03f, cabW, roofW)
        // Raked windshield
        glass.addSculptedLoft(roofFront, bodyH + 0.05f, roofH - 0.03f, cabW, roofW, cabFront, bodyH + 0.02f, bodyH + 0.06f, cabW * 1.02f, cabW * 0.94f, capEnd = true)

        // Painted metallic roof cap slightly above glass
        body.addSculptedLoft(roofRear - 0.08f, roofH - 0.04f, roofH + 0.02f, roofW * 0.98f, roofW * 0.90f, roofFront + 0.06f, roofH - 0.04f, roofH + 0.02f, roofW * 0.98f, roofW * 0.90f, capStart = true, capEnd = true)

        // Side aerodynamic mirrors
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(hl * 0.32f, bodyH + 0.12f, side * (hw * 0.92f), 0.10f, 0.06f, 0.18f)
            body.addBox(hl * 0.30f, bodyH + 0.16f, side * (hw * 1.02f), 0.20f, 0.12f, 0.18f)
        }

        // 3. Matte carbon aero splitter, side skirts, grille & rear diffuser
        trim.addBox(hl * 0.96f, groundY - 0.02f, 0f, 0.24f, 0.07f, wid * 0.92f)
        trim.addBox(hl * 0.99f, groundY + 0.16f, 0f, 0.08f, 0.20f, wid * 0.56f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.96f, len * 0.56f, 0.08f, 0.10f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.96f, len * 0.56f, 0.08f, 0.10f)
        // Rear diffuser with vertical fins
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.20f, 0.20f, wid * 0.78f)
        for (finZ in floatArrayOf(-0.34f, -0.14f, 0.14f, 0.34f)) {
            trim.addBox(-hl - 0.04f, groundY + 0.04f, finZ, 0.10f, 0.16f, 0.04f)
        }

        // Rear GT Wing Spoiler
        if (hasWing) {
            val wingY = bodyH + (if (wideSuper) 0.36f else 0.32f)
            val wingX = -hl + 0.18f
            trim.addBox(wingX, bodyH + 0.18f, -hw * 0.42f, 0.16f, 0.28f, 0.06f)
            trim.addBox(wingX, bodyH + 0.18f, hw * 0.42f, 0.16f, 0.28f, 0.06f)
            trim.addBox(wingX - 0.04f, wingY, 0f, 0.30f, 0.06f, wid * 0.94f)
            // Wing endplates
            body.addBox(wingX - 0.04f, wingY, -hw * 0.94f, 0.34f, 0.18f, 0.04f)
            body.addBox(wingX - 0.04f, wingY, hw * 0.94f, 0.34f, 0.18f, 0.04f)
        }

        // Quad Chrome Exhaust Tips
        for (ez in floatArrayOf(-0.56f, -0.44f, 0.44f, 0.56f)) {
            chrome.addBox(-hl - 0.04f, groundY + 0.08f, ez, 0.14f, 0.09f, 0.09f)
        }
        // Front chrome grille outline
        chrome.addBox(hl + 0.01f, groundY + 0.24f, 0f, 0.04f, 0.04f, wid * 0.50f)

        // 4. Sculpted LED Headlights & Taillights
        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.95f, bodyH - 0.22f, side * hw * 0.66f, 0.22f, 0.11f, 0.38f)
            taillights.addBox(-hl - 0.01f, bodyH - 0.02f, side * hw * 0.66f, 0.08f, 0.13f, 0.48f)
            reverseLights.addBox(-hl - 0.01f, bodyH - 0.02f, side * hw * 0.32f, 0.07f, 0.07f, 0.16f)
        }
        if (wideSuper) {
            // Connecting rear LED blade for supercar
            taillights.addBox(-hl - 0.01f, bodyH - 0.02f, 0f, 0.07f, 0.06f, wid * 0.72f)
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

        // Executive 3-box cabin greenhouse
        val cabW = hw * 0.82f
        val roofW = hw * 0.70f
        glass.addSculptedLoft(-hl * 0.58f, beltY, beltY + 0.06f, cabW, cabW * 0.96f, -hl * 0.30f, beltY, roofY - 0.03f, cabW, roofW, capStart = true)
        glass.addSculptedLoft(-hl * 0.30f, beltY, roofY - 0.03f, cabW, roofW, hl * 0.22f, beltY, roofY - 0.03f, cabW, roofW)
        glass.addSculptedLoft(hl * 0.22f, beltY, roofY - 0.03f, cabW, roofW, hl * 0.50f, beltY, beltY + 0.04f, cabW, cabW * 0.96f, capEnd = true)

        // Metallic roof & side mirrors
        body.addSculptedLoft(-hl * 0.32f, roofY - 0.04f, roofY + 0.02f, roofW, roofW * 0.94f, hl * 0.24f, roofY - 0.04f, roofY + 0.02f, roofW, roofW * 0.94f, capStart = true, capEnd = true)
        for (side in floatArrayOf(-1f, 1f)) {
            body.addBox(hl * 0.34f, beltY + 0.14f, side * (hw * 1.02f), 0.18f, 0.12f, 0.18f)
        }

        // Kidney-style front grille & dual exhausts
        trim.addBox(hl + 0.01f, groundY + 0.24f, 0f, 0.06f, 0.26f, wid * 0.46f)
        chrome.addBox(hl + 0.02f, groundY + 0.24f, 0f, 0.04f, 0.28f, 0.05f)
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.16f, 0.18f, wid * 0.80f)
        for (ez in floatArrayOf(-0.56f, 0.56f)) {
            chrome.addBox(-hl - 0.03f, groundY + 0.08f, ez, 0.12f, 0.09f, 0.12f)
        }

        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.96f, beltY - 0.22f, side * hw * 0.68f, 0.18f, 0.12f, 0.36f)
            taillights.addBox(-hl - 0.01f, beltY - 0.10f, side * hw * 0.68f, 0.08f, 0.15f, 0.46f)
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

        // Bold G-Class luxury off-roader proportions
        body.addSculptedLoft(-hl, groundY, beltY, hw * 0.96f, hw * 0.94f, hl * 0.52f, groundY, beltY, hw * 0.98f, hw * 0.95f, capStart = true)
        body.addSculptedLoft(hl * 0.52f, groundY, beltY, hw * 0.98f, hw * 0.95f, hl, groundY + 0.04f, beltY - 0.08f, hw * 0.92f, hw * 0.88f, capEnd = true)

        // Full-length tall SUV greenhouse
        val cabW = hw * 0.88f
        val roofW = hw * 0.82f
        glass.addSculptedLoft(-hl * 0.90f, beltY, roofY - 0.05f, cabW, roofW, hl * 0.28f, beltY, roofY - 0.05f, cabW, roofW, capStart = true)
        glass.addSculptedLoft(hl * 0.28f, beltY, roofY - 0.05f, cabW, roofW, hl * 0.48f, beltY, beltY + 0.05f, cabW, cabW * 0.96f, capEnd = true)

        // Roof panel + roof luggage rails + rear spare tire carrier
        body.addBox(-hl * 0.32f, roofY - 0.01f, 0f, len * 0.62f, 0.08f, roofW * 1.94f)
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(-hl * 0.30f, roofY + 0.08f, side * roofW * 0.82f, len * 0.56f, 0.06f, 0.07f)
            body.addBox(hl * 0.36f, beltY + 0.18f, side * (hw * 1.04f), 0.18f, 0.16f, 0.20f)
            // Rugged wheel-arch fender flares
            trim.addBox(hl * 0.62f, groundY + 0.24f, side * hw * 0.98f, 0.98f, 0.44f, 0.12f)
            trim.addBox(-hl * 0.60f, groundY + 0.24f, side * hw * 0.98f, 0.98f, 0.44f, 0.12f)
        }
        // Rear tailgate-mounted spare wheel pod
        trim.addBox(-hl - 0.14f, beltY - 0.08f, 0f, 0.26f, 0.72f, 0.72f)
        body.addBox(-hl - 0.26f, beltY - 0.08f, 0f, 0.06f, 0.58f, 0.58f)

        // Heavy front brush guard & grille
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

        // Razor-sharp futuristic EV wedge body
        body.addSculptedLoft(-hl, groundY + 0.10f, beltY + 0.14f, hw * 0.94f, hw * 0.88f, hl * 0.45f, groundY, beltY + 0.04f, hw * 1.00f, hw * 0.92f, capStart = true)
        body.addSculptedLoft(hl * 0.45f, groundY, beltY + 0.04f, hw * 1.00f, hw * 0.92f, hl, groundY + 0.08f, beltY - 0.24f, hw * 0.90f, hw * 0.84f, capEnd = true)

        // Seamless panoramic wedge canopy
        val cabW = hw * 0.82f
        val apexW = hw * 0.64f
        glass.addSculptedLoft(-hl * 0.84f, beltY + 0.10f, beltY + 0.16f, cabW, cabW * 0.92f, 0.05f, beltY + 0.04f, peakY, cabW, apexW, capStart = true)
        glass.addSculptedLoft(0.05f, beltY + 0.04f, peakY, cabW, apexW, hl * 0.64f, beltY - 0.02f, beltY + 0.02f, cabW, cabW * 0.90f, capEnd = true)

        // Metallic spine & aero side skirts
        body.addBox(-hl * 0.10f, peakY - 0.02f, 0f, 0.50f, 0.06f, apexW * 1.9f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.96f, len * 0.84f, 0.09f, 0.10f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.96f, len * 0.84f, 0.09f, 0.10f)
        trim.addBox(-hl + 0.04f, groundY + 0.06f, 0f, 0.18f, 0.22f, wid * 0.84f)
        chrome.addBox(hl * 0.98f, groundY + 0.08f, 0f, 0.06f, 0.05f, wid * 0.72f)

        // Full-width cyber LED lightbars front & back!
        headlights.addBox(hl + 0.01f, beltY - 0.24f, 0f, 0.08f, 0.09f, wid * 0.84f)
        taillights.addBox(-hl - 0.01f, beltY + 0.06f, 0f, 0.08f, 0.09f, wid * 0.86f)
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

        // Cargo box + forward cab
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
        val groundY = 0.24f
        val beltY = 0.72f
        val roofY = 1.14f

        // Ultra-sleek sculpted Roadster fuselage: low wedge nose, sinuous waist, muscular rear deck
        body.addSculptedLoft(-hl, groundY + 0.10f, beltY + 0.10f, hw * 0.88f, hw * 0.82f, -hl * 0.68f, groundY, beltY + 0.14f, hw * 1.00f, hw * 0.92f, capStart = true)
        body.addSculptedLoft(-hl * 0.68f, groundY, beltY + 0.14f, hw * 1.00f, hw * 0.92f, hl * 0.42f, groundY, beltY + 0.02f, hw * 0.98f, hw * 0.90f)
        body.addSculptedLoft(hl * 0.42f, groundY, beltY + 0.02f, hw * 0.98f, hw * 0.90f, hl * 0.86f, groundY, beltY - 0.16f, hw * 0.92f, hw * 0.82f)
        body.addSculptedLoft(hl * 0.86f, groundY, beltY - 0.16f, hw * 0.92f, hw * 0.82f, hl, groundY + 0.04f, beltY - 0.28f, hw * 0.80f, hw * 0.70f, capEnd = true)

        // Wrap-around targa glass canopy & sleek aero roll hoop
        val cabW = hw * 0.78f
        val roofW = hw * 0.60f
        glass.addSculptedLoft(-hl * 0.52f, beltY + 0.10f, beltY + 0.14f, cabW, cabW * 0.92f, -hl * 0.18f, beltY + 0.08f, roofY - 0.02f, cabW * 0.96f, roofW, capStart = true)
        glass.addSculptedLoft(-hl * 0.18f, beltY + 0.06f, roofY - 0.02f, cabW * 0.96f, roofW, hl * 0.22f, beltY + 0.05f, roofY - 0.02f, cabW * 0.96f, roofW)
        glass.addSculptedLoft(hl * 0.22f, beltY + 0.05f, roofY - 0.02f, cabW * 0.96f, roofW, hl * 0.56f, beltY + 0.02f, beltY + 0.04f, cabW, cabW * 0.90f, capEnd = true)

        // Targa arch spine + low-drag side camera mirrors
        body.addSculptedLoft(-hl * 0.24f, roofY - 0.03f, roofY + 0.02f, roofW * 0.94f, roofW * 0.86f, -hl * 0.04f, roofY - 0.03f, roofY + 0.02f, roofW * 0.94f, roofW * 0.86f, capStart = true, capEnd = true)
        for (side in floatArrayOf(-1f, 1f)) {
            trim.addBox(hl * 0.34f, beltY + 0.10f, side * (hw * 0.96f), 0.16f, 0.06f, 0.16f)
        }

        // Carbon aero splitter, side aero blades, rear diffuser & license plate SpaceX housing
        trim.addBox(hl * 0.95f, groundY - 0.02f, 0f, 0.24f, 0.06f, wid * 0.90f)
        trim.addBox(0f, groundY - 0.02f, hw * 0.96f, len * 0.58f, 0.07f, 0.10f)
        trim.addBox(0f, groundY - 0.02f, -hw * 0.96f, len * 0.58f, 0.07f, 0.10f)
        trim.addBox(-hl + 0.04f, groundY + 0.08f, 0f, 0.24f, 0.22f, wid * 0.84f)

        // Visible SpaceX COPV Pressurized Cold-Gas Cylinders mounted on the rear deck + Rear Rocket Thruster Nozzles!
        for (side in floatArrayOf(-1f, 1f)) {
            // Composite overwrapped pressure vessel (COPV) tank pods (metallic chrome & carbon bands)
            chrome.addBox(-hl * 0.64f, beltY + 0.14f, side * 0.34f, 0.72f, 0.22f, 0.24f)
            trim.addBox(-hl * 0.72f, beltY + 0.14f, side * 0.34f, 0.10f, 0.25f, 0.27f)
            trim.addBox(-hl * 0.54f, beltY + 0.14f, side * 0.34f, 0.10f, 0.25f, 0.27f)

            // Twin SpaceX Cold-Gas Rocket Thruster Bells behind rear deck
            trim.addBox(-hl - 0.03f, groundY + 0.26f, side * 0.34f, 0.18f, 0.18f, 0.20f)
            chrome.addBox(-hl - 0.09f, groundY + 0.26f, side * 0.34f, 0.10f, 0.13f, 0.15f)

            // Underside Perimeter Hover Thruster Pods (4 downward cold-gas vectoring bells)
            trim.addBox(hl * 0.52f, groundY - 0.03f, side * 0.76f, 0.24f, 0.10f, 0.24f)
            trim.addBox(-hl * 0.52f, groundY - 0.03f, side * 0.76f, 0.24f, 0.10f, 0.24f)
            chrome.addBox(hl * 0.52f, groundY - 0.07f, side * 0.76f, 0.16f, 0.05f, 0.16f)
            chrome.addBox(-hl * 0.52f, groundY - 0.07f, side * 0.76f, 0.16f, 0.05f, 0.16f)
        }

        // Razor LED Headlights & Sleek Roadster Rear Light Blade
        for (side in floatArrayOf(-1f, 1f)) {
            headlights.addBox(hl * 0.94f, beltY - 0.20f, side * hw * 0.66f, 0.26f, 0.07f, 0.42f)
            taillights.addBox(-hl - 0.01f, beltY + 0.02f, side * hw * 0.64f, 0.08f, 0.08f, 0.48f)
            reverseLights.addBox(-hl - 0.01f, beltY - 0.06f, side * hw * 0.26f, 0.06f, 0.05f, 0.14f)
        }
        taillights.addBox(-hl - 0.01f, beltY + 0.02f, 0f, 0.07f, 0.05f, wid * 0.68f)
    }
}
