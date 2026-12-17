import { apiBlob, saveBlob } from './client'
import { getExportAssetsUrl } from './generated/assets/assets'
import { getGetHandoverPdfUrl } from './generated/handovers/handovers'
import { getDownloadImportTemplateUrl } from './generated/imports/imports'
import { getPrintLabelsUrl } from './generated/labels/labels'
import type { ExportAssetsParams } from './generated/openAPIDefinition.schemas'
import { getGetOpnameReportUrl, getGetScanPhotoUrl } from './generated/opnames/opnames'
import { getGetMyHandoverPdfUrl, getGetSigningPdfUrl } from './generated/signing/signing'

/** Label PDF for a roll printer, one 50 × 25 mm page per asset (FR-QR-02). */
export async function downloadLabels(tags: string[]) {
  const pdf = await apiBlob(getPrintLabelsUrl(), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ tags }),
  })
  saveBlob(pdf, tags.length === 1 ? `label-${tags[0]}.pdf` : 'labels.pdf')
}

/** The filtered register as CSV (FR-AST-08). */
export async function downloadAssetsCsv(params: ExportAssetsParams) {
  saveBlob(await apiBlob(getExportAssetsUrl(params)), 'assets.csv')
}

/** The .xlsx import template for a category and its sub-categories (FR-ADD-10). */
export async function downloadImportTemplate(categoryId: number, categoryCode: string) {
  saveBlob(await apiBlob(getDownloadImportTemplateUrl({ categoryId })), `import-${categoryCode}.xlsx`)
}

/** A BAST as PDF: signed as stored, or the unsigned document while it waits (FR-CHK-03). */
export async function downloadBast(documentId: number, number: string) {
  saveBlob(await apiBlob(getGetHandoverPdfUrl(documentId)), `${number.replaceAll('/', '-')}.pdf`)
}

/** The BAST behind a signing link: unsigned to read before signing, or the signed copy to keep. */
export async function downloadSigningPdf(token: string, number: string) {
  saveBlob(await apiBlob(getGetSigningPdfUrl(token)), `${number.replaceAll('/', '-')}.pdf`)
}

/** A BAST the signed-in employee receives, opened in the app instead of through the link (FR-ESS-02). */
export async function downloadMyBast(id: number, number: string) {
  saveBlob(await apiBlob(getGetMyHandoverPdfUrl(id)), `${number.replaceAll('/', '-')}.pdf`)
}

/** The closing report of an audit (FR-AUD-09). */
export async function downloadOpnameReport(id: number, name: string) {
  saveBlob(await apiBlob(getGetOpnameReportUrl(id)), `opname-${name.replace(/[^\w-]+/g, '-')}.pdf`)
}

/** A photo taken with a mismatch, as an object URL; revoke it when done. */
export async function scanPhotoUrl(id: number, scanId: number) {
  return URL.createObjectURL(await apiBlob(getGetScanPhotoUrl(id, scanId)))
}
