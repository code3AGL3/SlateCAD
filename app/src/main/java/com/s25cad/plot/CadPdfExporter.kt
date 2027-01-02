package com.s25cad.plot

import android.app.Activity
import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.s25cad.core.Bounds2D
import com.s25cad.core.PageSetup
import com.s25cad.core.PaperSize
import com.s25cad.core.PlotOrientation
import com.s25cad.core.RenderBuffer
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Vector PDF exporter and Android system Print Spooler adapter backed by [CadPlotRenderer].
 */
object CadPdfExporter {

    /** Export a single-page pure-vector PDF at exact ISO/Letter sheet dimensions to [uri]. */
    fun exportToPdf(
        context: Context,
        uri: Uri,
        buffer: RenderBuffer,
        setup: PageSetup,
        extentsBounds: Bounds2D?,
        displayBounds: Bounds2D?,
    ): Result<String> = runCatching {
        val dimsPt = CadPlotMath.paperDimensionsPt(setup.paperSize, setup.orientation)
        val pageWidthPt = dimsPt.width.roundToInt().coerceAtLeast(1)
        val pageHeightPt = dimsPt.height.roundToInt().coerceAtLeast(1)

        val pdf = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create()
            val page = pdf.startPage(pageInfo)
            val transform = CadPlotRenderer.renderSheet(
                canvas = page.canvas,
                buffer = buffer,
                setup = setup,
                extentsBounds = extentsBounds,
                displayBounds = displayBounds,
                targetWidthPx = pageWidthPt.toFloat(),
                targetHeightPx = pageHeightPt.toFloat(),
                drawPreviewMarginGuides = false,
                context = context,
            )
            pdf.finishPage(page)

            val output = context.contentResolver.openOutputStream(uri, "w")
                ?: error("Could not open PDF destination for writing")
            output.use { stream ->
                pdf.writeTo(stream)
            }
            CadPlotMath.formatScaleSummary(setup, transform)
        } finally {
            pdf.close()
        }
    }

    /** Launch Android's native print sheet with a matching media size and orientation. */
    fun printDrawing(
        activity: Activity,
        jobName: String,
        buffer: RenderBuffer,
        setup: PageSetup,
        extentsBounds: Bounds2D?,
        displayBounds: Bounds2D?,
    ) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val baseMedia = when (setup.paperSize) {
            PaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
            PaperSize.A3 -> PrintAttributes.MediaSize.ISO_A3
            PaperSize.A2 -> PrintAttributes.MediaSize.ISO_A2
            PaperSize.A1 -> PrintAttributes.MediaSize.ISO_A1
            PaperSize.A0 -> PrintAttributes.MediaSize.ISO_A0
            PaperSize.LETTER -> PrintAttributes.MediaSize.NA_LETTER
        }
        val mediaSize = if (setup.orientation == PlotOrientation.LANDSCAPE) {
            baseMedia.asLandscape()
        } else {
            baseMedia.asPortrait()
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(
                if (setup.plotStyle == com.s25cad.core.PlotStyle.COLOR) {
                    PrintAttributes.COLOR_MODE_COLOR
                } else {
                    PrintAttributes.COLOR_MODE_MONOCHROME
                },
            )
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        val adapter = SlateCadPrintAdapter(
            context = activity,
            jobName = jobName,
            buffer = buffer,
            setup = setup,
            extentsBounds = extentsBounds,
            displayBounds = displayBounds,
        )
        printManager.print(jobName, adapter, attrs)
    }

    private class SlateCadPrintAdapter(
        private val context: Context,
        private val jobName: String,
        private val buffer: RenderBuffer,
        private val setup: PageSetup,
        private val extentsBounds: Bounds2D?,
        private val displayBounds: Bounds2D?,
    ) : PrintDocumentAdapter() {

        private var currentAttributes: PrintAttributes? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            currentAttributes = newAttributes
            val safeFile = "${jobName.substringBeforeLast('.').ifBlank { "SlateCAD" }}.pdf"
            val info = PrintDocumentInfo.Builder(safeFile)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            val attrs = currentAttributes ?: PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
                .build()
            val pdf = PrintedPdfDocument(context, attrs)
            try {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                val page = pdf.startPage(0)
                val w = ceil(page.info.pageWidth.toDouble()).toFloat()
                val h = ceil(page.info.pageHeight.toDouble()).toFloat()
                val effectiveOrientation = if (w >= h) PlotOrientation.LANDSCAPE else PlotOrientation.PORTRAIT
                val printSetup = setup.copy(orientation = effectiveOrientation)
                CadPlotRenderer.renderSheet(
                    canvas = page.canvas,
                    buffer = buffer,
                    setup = printSetup,
                    extentsBounds = extentsBounds,
                    displayBounds = displayBounds,
                    targetWidthPx = w,
                    targetHeightPx = h,
                    drawPreviewMarginGuides = false,
                    context = context,
                )
                pdf.finishPage(page)

                FileOutputStream(destination.fileDescriptor).use { out ->
                    pdf.writeTo(out)
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (t: Throwable) {
                callback.onWriteFailed(t.message ?: "Print export failed")
            } finally {
                pdf.close()
            }
        }
    }
}
