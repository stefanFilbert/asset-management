import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ApiError } from '@/api/client'
import { useErrorMessage } from '@/api/errors'
import { downloadLabels } from '@/api/files'
import {
  useCreateAsset,
  useGetCategory,
  useListCategories,
  useListDepartments,
  useListLocations,
  useUpdateAsset,
} from '@/api/generated'
import type { AssetRequest, AssetView, CustomField } from '@/api/generated/openAPIDefinition.schemas'
import { useScopes } from '@/auth/permissions'
import { treeOrder } from '@/lib/tree'

type Values = Record<string, string>

const STEPS = ['type', 'details', 'purchase', 'place'] as const
const CONDITIONS = ['GOOD', 'FAIR', 'POOR', 'BROKEN'] as const
const METHODS = ['STRAIGHT_LINE', 'DECLINING_BALANCE', 'NONE'] as const
const CURRENCIES = ['IDR', 'USD'] as const
type After = 'view' | 'another' | 'print'

const inScope = (scopes: string[], group?: string) => scopes.includes('ALL') || (!!group && scopes.includes(group))

/** Form state as strings, the way inputs hold them; converted to the API shape on save. */
function initialValues(asset?: AssetView): Values {
  const v: Values = {
    group: asset?.group ?? '',
    categoryId: asset?.categoryId?.toString() ?? '',
    name: asset?.name ?? '',
    brand: asset?.brand ?? '',
    model: asset?.model ?? '',
    serial: asset?.serial ?? '',
    hostname: asset?.hostname ?? '',
    condition: asset?.condition ?? 'GOOD',
    purchaseCost: asset?.purchaseCost?.toString() ?? '',
    purchaseCurrency: asset?.purchaseCurrency ?? 'IDR',
    purchaseDate: asset?.purchaseDate ?? '',
    vendor: asset?.vendor ?? '',
    poNumber: asset?.poNumber ?? '',
    warrantyEnd: asset?.warrantyEnd ?? '',
    depreciationMethod: asset?.depreciationMethod ?? '',
    usefulLifeMonths: asset?.usefulLifeMonths?.toString() ?? '',
    locationId: asset?.locationId?.toString() ?? '',
    departmentId: asset?.departmentId?.toString() ?? '',
  }
  for (const [key, value] of Object.entries(asset?.customFields ?? {})) v[`cf.${key}`] = String(value)
  return v
}

function toRequest(v: Values, fields: CustomField[], draft: boolean): AssetRequest {
  const text = (key: string) => v[key] || undefined
  const number = (key: string) => (v[key] ? Number(v[key]) : undefined)
  const customFields: Record<string, unknown> = {}
  for (const f of fields) {
    const value = v[`cf.${f.key}`]
    // Encrypted fields left empty are not sent, so the server keeps the stored secret.
    if (value) customFields[f.key!] = f.type === 'BOOLEAN' ? value === 'true' : value
  }
  return {
    categoryId: Number(v.categoryId),
    name: v.name,
    brand: text('brand'),
    model: text('model'),
    serial: text('serial'),
    hostname: v.group === 'IT' ? text('hostname') : undefined,
    condition: v.condition as AssetRequest['condition'],
    purchaseCost: number('purchaseCost'),
    purchaseCurrency: v.purchaseCurrency as AssetRequest['purchaseCurrency'],
    purchaseDate: text('purchaseDate'),
    vendor: text('vendor'),
    poNumber: text('poNumber'),
    warrantyEnd: text('warrantyEnd'),
    depreciationMethod: (text('depreciationMethod') as AssetRequest['depreciationMethod']) ?? undefined,
    usefulLifeMonths: v.depreciationMethod && v.depreciationMethod !== 'NONE' ? number('usefulLifeMonths') : undefined,
    locationId: number('locationId'),
    departmentId: number('departmentId'),
    customFields,
    draft,
  }
}

/** P06 Add / edit asset (FR-ADD-01…05, 08): four steps; each step is checked before the next. */
export function AssetForm({ asset }: { asset?: AssetView }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const editScopes = useScopes('ASSET_EDIT')
  const costScopes = useScopes('ASSET_COST_VIEW')
  const [values, setValues] = useState<Values>(() => initialValues(asset))
  const [step, setStep] = useState(0)
  const [saved, setSaved] = useState<string>()
  const set = (patch: Values) => setValues((v) => ({ ...v, ...patch }))

  // Inactive entries are offered only when the asset already uses them, so editing never silently clears them.
  const usable = <T extends { id?: number; active?: boolean }>(items: T[] | undefined, current?: number) =>
    (items ?? []).filter((i) => i.active || i.id === current)
  const categories = usable(useListCategories({ includeInactive: true }).data, asset?.categoryId)
  const locations = usable(useListLocations({ includeInactive: true }).data, asset?.locationId)
  const departments = usable(useListDepartments({ includeInactive: true }).data, asset?.departmentId)
  const categoryId = Number(values.categoryId)
  const { data: category } = useGetCategory(categoryId, { query: { enabled: categoryId > 0 } })
  const fields = category?.fields ?? []
  const groups = (['IT', 'COMPANY'] as const).filter((g) => inScope(editScopes, g))

  const onSaved = async (result: AssetView, after: After) => {
    await queryClient.invalidateQueries({ predicate: (q) => String(q.queryKey[0]).startsWith('/api/v1/assets') })
    if (after === 'print') await downloadLabels([result.tag!]).catch(() => undefined)
    if (after === 'another') {
      // Keep type, category and place: the next asset is usually the same kind, in the same room.
      setValues({ ...initialValues(), group: values.group, categoryId: values.categoryId, locationId: values.locationId, departmentId: values.departmentId })
      setStep(1)
      setSaved(result.tag)
      return
    }
    void navigate({ to: '/assets/$tag', params: { tag: result.tag! } })
  }
  const create = useCreateAsset()
  const update = useUpdateAsset({ request: { headers: { 'If-Match': `"${asset?.version ?? 0}"` } } })
  const mutation = asset ? update : create
  const fieldErrors = (mutation.error instanceof ApiError ? mutation.error.problem.errors : undefined) as Record<string, string> | undefined

  const save = (draft: boolean, after: After) => {
    setSaved(undefined)
    const data = toRequest(values, fields, draft)
    const onError = (e: unknown) => {
      if (e instanceof ApiError && e.problem.code === 'INVALID_CUSTOM_FIELDS') setStep(1)
    }
    if (asset) update.mutate({ tag: asset.tag!, data }, { onSuccess: (r) => void onSaved(r, after), onError })
    else create.mutate({ data }, { onSuccess: (r) => void onSaved(r, after), onError })
  }

  const isDraftAsset = asset?.status === 'DRAFT'
  const last = step === STEPS.length - 1
  const effective = category?.effectiveDepreciation?.method
    ? `${t(`categories.${category.effectiveDepreciation.method}`)}${category.effectiveUsefulLifeMonths ? `, ${t('assetForm.months', { n: category.effectiveUsefulLifeMonths })}` : ''}`
    : t('assetForm.noDefault')

  return (
    <form
      className="max-w-3xl"
      onSubmit={(e) => {
        e.preventDefault()
        const submitter = (e.nativeEvent as SubmitEvent).submitter as HTMLButtonElement | null
        if (!last) setStep(step + 1)
        else save(false, (submitter?.value as After) || 'view')
      }}
    >
      <ol className="mb-4 flex gap-2 text-sm">
        {STEPS.map((s, i) => (
          <li key={s} aria-current={i === step ? 'step' : undefined} className={`rounded px-2 py-1 ${i === step ? 'bg-slate-900 text-white' : 'bg-slate-100'}`}>
            {i + 1}. {t(`assetForm.steps.${s}`)}
          </li>
        ))}
      </ol>
      <p className="sr-only" aria-live="polite">{t('assetForm.stepOf', { n: step + 1, total: STEPS.length })}</p>

      <fieldset className="grid grid-cols-2 gap-3 rounded border bg-white p-4">
        <legend className="px-1 font-medium">{t(`assetForm.steps.${STEPS[step]}`)}</legend>

        {step === 0 && (
          <>
            <fieldset className="col-span-2 flex gap-4 text-sm">
              <legend className="mb-1">{t('assetForm.group')}</legend>
              {groups.map((g) => (
                <label key={g} className="flex items-center gap-2">
                  <input
                    type="radio"
                    name="group"
                    required
                    disabled={!!asset}
                    checked={values.group === g}
                    onChange={() => set({ group: g, categoryId: '' })}
                  />
                  {t(`assets.${g}`)}
                </label>
              ))}
            </fieldset>
            <label className="col-span-2 flex flex-col gap-1 text-sm">
              {t('assets.category')}
              <select required value={values.categoryId} onChange={(e) => set({ categoryId: e.target.value })} className="rounded border px-2 py-1.5 whitespace-pre">
                <option value="" />
                {treeOrder(categories.filter((c) => c.group === values.group)).map(({ item, depth }) => (
                  <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>
                ))}
              </select>
            </label>
          </>
        )}

        {step === 1 && (
          <>
            <Text label={t('assets.name')} name="name" values={values} set={set} required maxLength={160} wide />
            <Text label={t('assetForm.brand')} name="brand" values={values} set={set} maxLength={80} />
            <Text label={t('assetForm.model')} name="model" values={values} set={set} maxLength={120} />
            <Text label={t('assetForm.serial')} name="serial" values={values} set={set} maxLength={80} />
            {values.group === 'IT' && <Text label={t('assetForm.hostname')} name="hostname" values={values} set={set} maxLength={63} />}
            <label className="flex flex-col gap-1 text-sm">
              {t('assets.condition')}
              <select value={values.condition} onChange={(e) => set({ condition: e.target.value })} className="rounded border px-2 py-1.5">
                {CONDITIONS.map((c) => <option key={c} value={c}>{t(`assets.conditions.${c}`)}</option>)}
              </select>
            </label>
            {fields.map((f) => (
              <CustomFieldInput
                key={f.key}
                field={f}
                value={values[`cf.${f.key}`] ?? ''}
                onChange={(value) => set({ [`cf.${f.key}`]: value })}
                required={!!f.required && !isDraftAsset && !(f.type === 'ENCRYPTED_TEXT' && asset?.secretFields?.includes(f.key!))}
                secretSet={asset?.secretFields?.includes(f.key!)}
                error={fieldErrors?.[f.key!]}
              />
            ))}
          </>
        )}

        {step === 2 && (
          <>
            <Text label={t('assetForm.purchaseDate')} name="purchaseDate" type="date" values={values} set={set} />
            {inScope(costScopes, values.group) && (
              <>
                <Text label={t('assets.cost')} name="purchaseCost" type="number" min={0} step="0.01" values={values} set={set} />
                <label className="flex flex-col gap-1 text-sm">
                  {t('assetForm.currency')}
                  <select value={values.purchaseCurrency} onChange={(e) => set({ purchaseCurrency: e.target.value })} className="rounded border px-2 py-1.5">
                    {CURRENCIES.map((c) => <option key={c} value={c}>{c}</option>)}
                  </select>
                </label>
              </>
            )}
            <Text label={t('assetForm.vendor')} name="vendor" values={values} set={set} maxLength={160} />
            <Text label={t('assetForm.poNumber')} name="poNumber" values={values} set={set} maxLength={64} />
            <Text label={t('assets.warrantyEnd')} name="warrantyEnd" type="date" values={values} set={set} />
            <label className="flex flex-col gap-1 text-sm">
              {t('assetForm.depreciationMethod')}
              <select value={values.depreciationMethod} onChange={(e) => set({ depreciationMethod: e.target.value })} className="rounded border px-2 py-1.5">
                <option value="">{t('assetForm.categoryDefault', { value: effective })}</option>
                {METHODS.map((m) => <option key={m} value={m}>{t(`categories.${m}`)}</option>)}
              </select>
            </label>
            {values.depreciationMethod && values.depreciationMethod !== 'NONE' && (
              <Text label={t('assetForm.usefulLife')} name="usefulLifeMonths" type="number" min={1} max={600} required values={values} set={set} />
            )}
          </>
        )}

        {step === 3 && (
          <>
            <label className="col-span-2 flex flex-col gap-1 text-sm">
              {t('assets.location')}
              <select value={values.locationId} onChange={(e) => set({ locationId: e.target.value })} className="rounded border px-2 py-1.5 whitespace-pre">
                <option value="">{t('assetForm.none')}</option>
                {treeOrder(locations).map(({ item, depth }) => <option key={item.id} value={item.id}>{`${'  '.repeat(depth)}${item.name}`}</option>)}
              </select>
            </label>
            <label className="col-span-2 flex flex-col gap-1 text-sm">
              {t('assets.department')}
              <select value={values.departmentId} onChange={(e) => set({ departmentId: e.target.value })} className="rounded border px-2 py-1.5">
                <option value="">{t('assetForm.none')}</option>
                {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
              </select>
            </label>
          </>
        )}
      </fieldset>

      <div className="mt-4 flex flex-wrap items-center gap-2">
        {step > 0 && <button type="button" onClick={() => setStep(step - 1)} className="rounded border px-4 py-1.5 text-sm">{t('assetForm.back')}</button>}
        {!last && <button type="submit" className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('assetForm.next')}</button>}
        {last && (
          <>
            <button type="submit" value="view" disabled={mutation.isPending} className="rounded bg-slate-900 px-4 py-1.5 text-sm text-white">{t('assetForm.save')}</button>
            {!asset && (
              <>
                <button type="submit" value="another" disabled={mutation.isPending} className="rounded border px-4 py-1.5 text-sm">{t('assetForm.saveAndAnother')}</button>
                <button type="submit" value="print" disabled={mutation.isPending} className="rounded border px-4 py-1.5 text-sm">{t('assetForm.saveAndPrint')}</button>
              </>
            )}
          </>
        )}
        {!asset && step > 0 && values.categoryId && (
          <button type="button" disabled={mutation.isPending || !values.name} onClick={() => save(true, 'view')} className="rounded border px-4 py-1.5 text-sm disabled:opacity-40">
            {t('assetForm.saveDraft')}
          </button>
        )}
        <p role="status" className="text-sm">
          {saved && <span className="text-green-700">{t('assetForm.saved', { tag: saved })}</span>}
          {mutation.isError && <span className="text-red-700">{errorMessage(mutation.error)}</span>}
        </p>
      </div>
    </form>
  )
}

function Text({ label, name, values, set, wide, ...input }: {
  label: string
  name: string
  values: Values
  set: (patch: Values) => void
  wide?: boolean
} & Omit<React.InputHTMLAttributes<HTMLInputElement>, 'name' | 'value' | 'onChange'>) {
  return (
    <label className={`flex flex-col gap-1 text-sm ${wide ? 'col-span-2' : ''}`}>
      {label}
      <input {...input} name={name} value={values[name] ?? ''} onChange={(e) => set({ [name]: e.target.value })} className="rounded border px-2 py-1.5" />
    </label>
  )
}

/** One category field, rendered by its type (FR-ADD-04). */
function CustomFieldInput({ field, value, onChange, required, secretSet, error }: {
  field: CustomField
  value: string
  onChange: (value: string) => void
  required: boolean
  secretSet?: boolean
  error?: string
}) {
  const { t } = useTranslation()
  const errorId = `cf-error-${field.key}`
  const common = { required, 'aria-invalid': !!error, 'aria-describedby': error ? errorId : undefined, className: 'rounded border px-2 py-1.5' }
  return (
    <label className="flex flex-col gap-1 text-sm">
      {field.label}
      {field.type === 'DROPDOWN' || field.type === 'BOOLEAN' ? (
        <select {...common} value={value} onChange={(e) => onChange(e.target.value)}>
          <option value="" />
          {field.type === 'BOOLEAN'
            ? [<option key="t" value="true">{t('assetForm.yes')}</option>, <option key="f" value="false">{t('assetForm.no')}</option>]
            : field.options?.map((o) => <option key={o} value={o}>{o}</option>)}
        </select>
      ) : (
        <input
          {...common}
          type={{ NUMBER: 'number', DATE: 'date', ENCRYPTED_TEXT: 'password' }[field.type as string] ?? 'text'}
          step={field.type === 'NUMBER' ? 'any' : undefined}
          maxLength={field.type === 'TEXT' || field.type === 'ENCRYPTED_TEXT' ? 2000 : undefined}
          autoComplete={field.type === 'ENCRYPTED_TEXT' ? 'new-password' : undefined}
          placeholder={field.type === 'ENCRYPTED_TEXT' ? t(secretSet ? 'assetForm.secretSet' : 'assetForm.secretEmpty') : undefined}
          value={value}
          onChange={(e) => onChange(e.target.value)}
        />
      )}
      {error && <span id={errorId} className="text-red-700">{t(`customFieldErrors.${error}`)}</span>}
    </label>
  )
}
