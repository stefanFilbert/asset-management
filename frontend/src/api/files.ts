import { apiBlob, saveBlob } from './client'
import { getExportAssetsUrl } from './generated/assets/assets'
import { getDownloadImportTemplateUrl } from './generated/imports/imports'
import { getPrintLabelsUrl } from './generated/labels/labels'
import type { ExportAssetsParams } from './generated/openAPIDefinition.schemas'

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
