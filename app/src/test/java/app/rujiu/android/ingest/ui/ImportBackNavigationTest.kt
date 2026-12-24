package app.rujiu.android.ingest.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportBackNavigationTest {
    @Test
    fun everyStepHasSingleDeterministicBackTarget() {
        assertEquals(ImportBackTarget.EXIT_TO_SOURCE, resolveImportBackTarget(ImportStep.INTRO))
        assertEquals(ImportBackTarget.CANCEL_PARSE_TO_INTRO, resolveImportBackTarget(ImportStep.PARSING))
        assertEquals(ImportBackTarget.BACK_TO_INTRO, resolveImportBackTarget(ImportStep.CANDIDATES))
        assertEquals(ImportBackTarget.BACK_TO_CANDIDATES, resolveImportBackTarget(ImportStep.CONFIGURE))
        assertEquals(ImportBackTarget.CONFIRM_CANCEL_IMPORT, resolveImportBackTarget(ImportStep.IMPORTING))
        assertEquals(ImportBackTarget.FINISH_TO_MESSAGES, resolveImportBackTarget(ImportStep.REPORT))
        assertEquals(ImportBackTarget.BACK_FROM_ERROR, resolveImportBackTarget(ImportStep.ERROR))
        assertEquals(ImportBackTarget.BACK_FROM_ERROR, resolveImportBackTarget(ImportStep.ERROR, ImportErrorOrigin.PARSE))
    }
}
