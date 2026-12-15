import { useQueryClient } from '@tanstack/react-query'
import { createFileRoute } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useErrorMessage } from '@/api/errors'
import { getListLocationsQueryKey, useCreateLocation, useListLocations, useUpdateLocation } from '@/api/generated'
import type { CreateLocationKind, LocationView } from '@/api/generated/openAPIDefinition.schemas'

/** FR-LOC-01/02: site › floor › room. Locations are deactivated, never deleted. */
export const Route = createFileRoute('/_app/settings/locations')({
  component: LocationsPage,
})

const CHILD_KIND = { SITE: 'FLOOR', FLOOR: 'ROOM', ROOM: null } as const

type Editing = { mode: 'add'; parentId: number | null; kind: CreateLocationKind } | { mode: 'edit'; location: LocationView }

function LocationsPage() {
  const { t } = useTranslation()
  const [showInactive, setShowInactive] = useState(false)
  const [editing, setEditing] = useState<Editing | null>(null)
  const { data: locations, isPending, isError } = useListLocations({ includeInactive: showInactive })

  const children = (parentId: number | null) =>
    (locations ?? []).filter((l) => (l.parentId ?? null) === parentId)

  const renderNode = (location: LocationView) => {
    const childKind = CHILD_KIND[location.kind ?? 'ROOM']
    return (
      <li key={location.id} className="mt-1">
        <LocationRow
          location={location}
          childKind={childKind}
          onEdit={() => setEditing({ mode: 'edit', location })}
          onAddChild={() => childKind && setEditing({ mode: 'add', parentId: location.id ?? null, kind: childKind })}
        />
        {editing && isEditingHere(editing, location) && <LocationForm editing={editing} onDone={() => setEditing(null)} />}
        <ul className="ml-6 border-l pl-3">{children(location.id ?? null).map(renderNode)}</ul>
      </li>
    )
  }

  return (
    <section className="p-6">
      <div className="mb-4 flex items-center gap-4">
        <h1 className="text-xl font-semibold">{t('pages.locations')}</h1>
        <button type="button" onClick={() => setEditing({ mode: 'add', parentId: null, kind: 'SITE' })} className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
          {t('locations.addSite')}
        </button>
        <label className="ml-auto flex items-center gap-2 text-sm">
          <input type="checkbox" checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
          {t('common.showInactive')}
        </label>
      </div>
      {editing?.mode === 'add' && editing.parentId === null && <LocationForm editing={editing} onDone={() => setEditing(null)} />}
      {isPending && <p className="text-slate-500">{t('common.loading')}</p>}
      {isError && <p className="text-red-700">{t('common.loadError')}</p>}
      {locations?.length === 0 && <p className="text-slate-500">{t('common.empty')}</p>}
      <ul>{children(null).map(renderNode)}</ul>
    </section>
  )
}

function isEditingHere(editing: Editing, location: LocationView) {
  return editing.mode === 'edit' ? editing.location.id === location.id : editing.parentId === location.id
}

function LocationRow({ location, childKind, onEdit, onAddChild }: {
  location: LocationView
  childKind: CreateLocationKind | null
  onEdit: () => void
  onAddChild: () => void
}) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const toggle = useUpdateLocation({
    mutation: { onSuccess: () => queryClient.invalidateQueries({ queryKey: getListLocationsQueryKey() }) },
  })
  return (
    <div className="flex items-center gap-3 rounded px-2 py-1 hover:bg-white">
      <span className="text-xs uppercase text-slate-500">{t(`locations.${location.kind}`)}</span>
      <span className={location.active ? '' : 'text-slate-400 line-through'}>{location.name}</span>
      <div className="ml-auto flex gap-2 text-sm">
        {childKind && location.active && (
          <button type="button" onClick={onAddChild} className="underline">
            {t('locations.addChild', { kind: t(`locations.${childKind}`).toLowerCase() })}
          </button>
        )}
        <button type="button" onClick={onEdit} className="underline">{t('common.edit')}</button>
        <button
          type="button"
          onClick={() => toggle.mutate({ id: location.id!, data: { name: location.name!, active: !location.active } })}
          className="underline"
        >
          {location.active ? t('common.deactivate') : t('common.activate')}
        </button>
      </div>
      {toggle.isError && <span role="alert" className="text-sm text-red-700">{errorMessage(toggle.error)}</span>}
    </div>
  )
}

function LocationForm({ editing, onDone }: { editing: Editing; onDone: () => void }) {
  const { t } = useTranslation()
  const errorMessage = useErrorMessage()
  const queryClient = useQueryClient()
  const [name, setName] = useState(editing.mode === 'edit' ? editing.location.name ?? '' : '')
  const options = {
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getListLocationsQueryKey() })
        onDone()
      },
    },
  }
  const create = useCreateLocation(options)
  const update = useUpdateLocation(options)
  const error = create.error ?? update.error
  const kind = editing.mode === 'edit' ? editing.location.kind : editing.kind

  return (
    <form
      className="my-2 flex items-center gap-2"
      onSubmit={(e) => {
        e.preventDefault()
        if (editing.mode === 'edit') {
          update.mutate({ id: editing.location.id!, data: { name, active: editing.location.active ?? true } })
        } else {
          create.mutate({ data: { parentId: editing.parentId ?? undefined, kind: editing.kind, name } })
        }
      }}
    >
      <label className="sr-only" htmlFor="location-name">{t('common.name')}</label>
      <input
        id="location-name"
        autoFocus
        required
        maxLength={120}
        value={name}
        onChange={(e) => setName(e.target.value)}
        placeholder={t(`locations.${kind}`)}
        className="rounded border px-2 py-1"
      />
      <button type="submit" disabled={create.isPending || update.isPending} className="rounded bg-slate-900 px-3 py-1 text-sm text-white">
        {t('common.save')}
      </button>
      <button type="button" onClick={onDone} className="rounded border px-3 py-1 text-sm">{t('common.cancel')}</button>
      {error != null && <span role="alert" className="text-sm text-red-700">{errorMessage(error)}</span>}
    </form>
  )
}
