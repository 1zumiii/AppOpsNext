package dev.izumi.appopsnext.presentation.app_detail

import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.MiuiOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOpDisplayCatalogTest {
    private val labels = mapOf(
        R.string.app_op_label_camera to "相机",
        R.string.app_op_label_run_in_background to
            "后台运行",
    )
    private val englishLabels = mapOf(
        R.string.app_op_label_camera to "Camera",
        R.string.app_op_label_run_in_background to "Run in background",
    )

    @Test
    fun `uid entry replaces duplicate package entry as effective state`() {
        val items = AppOpDisplayCatalog.build(
            entries = listOf(
                entry("CAMERA", "allow", isUid = false),
                entry("CAMERA", "ignore", isUid = true),
            ),
            query = "",
            labelResolver = ::label,
            alternateLabelResolver = ::englishLabel,
        )

        val camera = items.single { it.operationName == "CAMERA" }
        assertEquals(AppOpScope.UID, camera.scope)
        assertEquals("ignore", camera.mode)
        assertEquals(false, camera.isImplicitDefault)
    }

    @Test
    fun `common privacy operations sort before background and unknown ops`() {
        val items = AppOpDisplayCatalog.build(
            entries = listOf(
                entry("VENDOR_PRIVATE_OP", "allow"),
                entry("RUN_IN_BACKGROUND", "allow"),
                entry("CAMERA", "ignore"),
            ),
            query = "",
            labelResolver = ::label,
            alternateLabelResolver = ::englishLabel,
        )

        assertEquals(
            true,
            items.indexOfFirst { it.operationName == "CAMERA" } <
                items.indexOfFirst { it.operationName == "RUN_IN_BACKGROUND" },
        )
        assertEquals(
            true,
            items.indexOfFirst { it.operationName == "RUN_IN_BACKGROUND" } <
                items.indexOfFirst { it.operationName == "VENDOR_PRIVATE_OP" },
        )
    }

    @Test
    fun `missing known operations are shown as implicit system defaults`() {
        val items = AppOpDisplayCatalog.build(
            entries = emptyList(),
            query = "camera",
            labelResolver = ::label,
            alternateLabelResolver = ::englishLabel,
        )

        assertEquals(1, items.size)
        assertEquals("CAMERA", items.single().operationName)
        assertEquals("default", items.single().mode)
        assertEquals(AppOpScope.PACKAGE, items.single().scope)
        assertEquals(true, items.single().isImplicitDefault)
    }

    @Test
    fun `search matches chinese english and raw operation names`() {
        val entries = listOf(
            entry("CAMERA", "ignore"),
            entry("RUN_IN_BACKGROUND", "allow"),
        )

        assertEquals(
            listOf("CAMERA"),
            build(entries, "相机"),
        )
        assertEquals(
            listOf("CAMERA"),
            build(entries, "camera"),
        )
        assertEquals(
            listOf("RUN_IN_BACKGROUND"),
            build(entries, "run_in"),
        )
        assertEquals(
            listOf("WAKE_LOCK"),
            build(emptyList(), "wake lock"),
        )
    }

    private fun build(
        entries: List<AppOpEntry>,
        query: String,
    ): List<String> =
        AppOpDisplayCatalog
            .build(entries, query, ::label, ::englishLabel)
            .map(AppOpDisplayItem::operationName)

    @Test fun `MIUI operations the device reports get labels but add no default rows`() {
        val items = AppOpDisplayCatalog.build(
            entries = listOf(entry("10008", "ask")),
            query = "",
            labelResolver = ::label,
        )

        val autoStart = items.single { it.operationName == "10008" }
        assertEquals(R.string.miui_op_label_auto_start, autoStart.labelRes)
        assertEquals("ask", autoStart.mode)
        assertEquals(1, items.count { MiuiOps.isMiuiOp(it.operationName) })
    }

    @Test fun `every catalogued MIUI code has a label and the monitor's stored name finds it`() {
        assertEquals(MiuiOps.CATALOGUED_CODES.toSet(), AppOpDisplayCatalog.miuiLabelledCodes)
        assertEquals(R.string.miui_op_label_auto_start, AppOpDisplayCatalog.labelResOf("android:10008"))
        assertEquals(null, AppOpDisplayCatalog.labelResOf("android:10054"))
    }

    private fun label(resourceId: Int): String =
        labels[resourceId] ?: "label-$resourceId"

    private fun englishLabel(resourceId: Int): String =
        englishLabels[resourceId] ?: "label-$resourceId"

    @Test fun `device operations beyond the catalog are listed after it as default rows`() {
        val items = AppOpDisplayCatalog.build(
            entries = listOf(entry("VENDOR_PRIVATE_OP", "allow")),
            query = "",
            labelResolver = ::label,
            extraOperations = listOf("NEW_IN_17", "CAMERA", "VENDOR_PRIVATE_OP", "NEW_IN_17"),
        )
        val added = items.filter { it.operationName == "NEW_IN_17" }
        assertEquals(1, added.size)
        assertEquals(true, added.single().isImplicitDefault)
        assertEquals(
            true,
            items.indexOfFirst { it.operationName == "NEW_IN_17" } >
                items.indexOfLast { it.labelRes != null },
        )
        assertEquals(1, items.count { it.operationName.equals("CAMERA", ignoreCase = true) })
        assertEquals("allow", items.single { it.operationName == "VENDOR_PRIVATE_OP" }.mode)
    }

    @Test fun `MIUI operations the device offers join the list with labels and can be searched`() {
        val extras = listOf("10008", "10054", "NEW_IN_17")
        val items = AppOpDisplayCatalog.build(
            entries = emptyList(),
            query = "",
            labelResolver = ::label,
            extraOperations = extras,
        )
        val autoStart = items.single { it.operationName == "10008" }
        assertEquals(R.string.miui_op_label_auto_start, autoStart.labelRes)
        assertEquals(true, autoStart.isImplicitDefault)
        assertEquals(null, items.single { it.operationName == "10054" }.labelRes)
        // Labelled MIUI rows follow the platform's own and precede unlabelled ones.
        assertEquals(
            true,
            items.indexOf(autoStart) < items.indexOfFirst { it.operationName == "NEW_IN_17" },
        )

        val found = AppOpDisplayCatalog.build(
            entries = emptyList(),
            query = label(R.string.miui_op_label_auto_start),
            labelResolver = ::label,
            extraOperations = extras,
        )
        assertEquals(listOf("10008"), found.map(AppOpDisplayItem::operationName))
    }

    @Test fun `known operations add only the labelled MIUI codes a device offers`() {
        val standard = AppOpDisplayCatalog.knownOperations()
        assertEquals(0, standard.count { MiuiOps.isMiuiOp(it.shellName) })

        val withMiui = AppOpDisplayCatalog.knownOperations(listOf(10008, 10054, 10008))
        val added = withMiui.filter { MiuiOps.isMiuiOp(it.shellName) }
        assertEquals(listOf("10008"), added.map(KnownAppOp::shellName))
        assertEquals("android:10008", added.single().stableName)
        assertEquals(R.string.miui_op_label_auto_start, added.single().labelRes)
        assertEquals(standard.size + 1, withMiui.size)
    }

    private fun entry(
        name: String,
        mode: String,
        isUid: Boolean = false,
    ) = AppOpEntry(
        name = name,
        mode = mode,
        details = null,
        hasUidModePrefix = isUid,
    )

    @Test
    fun `a controlled operation shows and writes the mode of its controller`() {
        val items = AppOpDisplayCatalog.build(
            entries = listOf(
                AppOpEntry("WIFI_SCAN", "allow", "time=+2m ago", false),
                AppOpEntry("COARSE_LOCATION", "ignore", null, true),
            ),
            query = "",
            labelResolver = { "label$it" },
        )

        val scan = items.single { it.operationName == "WIFI_SCAN" }
        assertEquals("ignore", scan.mode)
        assertEquals(AppOpScope.UID, scan.scope)
        assertEquals("time=+2m ago", scan.details)
        assertEquals("COARSE_LOCATION", scan.writableOperation)
    }

    @Test
    fun `a controlled operation is at the default while its controller has no record`() {
        val scan = AppOpDisplayCatalog.build(
            entries = listOf(AppOpEntry("WIFI_SCAN", "ignore", null, false)),
            query = "",
            labelResolver = { "label$it" },
        ).single { it.operationName == "WIFI_SCAN" }

        assertEquals("default", scan.mode)
        assertTrue(scan.isImplicitDefault)
    }
}
