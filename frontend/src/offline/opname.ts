import { liveQuery } from 'dexie'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '@/api/client'
import { listExpectedAssets, listMyOpnames, submitScans } from '@/api/generated'
import type { ScanRequest } from '@/api/generated/openAPIDefinition.schemas'
import { type CachedOpname, type ExpectedAsset, offlineDb, type QueuedScan, type ScanResult } from './db'

/** Scans go to the server in batches of at most this many (the API's limit). */
const BATCH = 50

export const tagKey = (tag: string) => tag.trim().toUpperCase()

/** Fetches the user's opnames in progress and keeps them for offline use; offline, returns what was kept. */
export async function refreshOpnames(): Promise<CachedOpname[]> {
  const list = await listMyOpnames()
  const cachedAt = new Date().toISOString()
  const rows = list.map((o) => ({ ...o, id: o.id!, cachedAt }))
  await offlineDb.transaction('rw', offlineDb.opnames, async () => {
    await offlineDb.opnames.clear()
    await offlineDb.opnames.bulkPut(rows)
  })
  return rows
}

/**
 * Downloads the expected assets of one location (FR-AUD-06). Results of scans still in the queue are laid over the
 * server's, so what was scanned here stays marked until the server has it.
 */
export async function cacheExpected(opnameId: number, locationId: number) {
  const list = await listExpectedAssets(opnameId, locationId)
  await offlineDb.transaction('rw', offlineDb.expected, offlineDb.scanQueue, async () => {
    await offlineDb.expected.where({ opnameId, locationId }).delete()
    await offlineDb.expected.bulkPut(list.map((e): ExpectedAsset => ({
      opnameId,
      locationId,
      tagKey: tagKey(e.tag!),
      tag: e.tag!,
      name: e.name ?? '',
      serial: e.serial,
      locationName: e.locationName,
      holderName: e.holderName,
      lastResult: e.lastResult,
    })))
    const pending = await offlineDb.scanQueue.where({ opnameId }).filter((s) => s.locationId === locationId).sortBy('scannedAt')
    for (const s of pending) await markExpected(s)
  })
}

/** Stores a scan on the phone first (FR-AUD-04); {@link syncScans} sends it when there is a connection. */
export async function queueScan(scan: Omit<QueuedScan, 'clientUuid' | 'scannedAt' | 'state'>) {
  const queued: QueuedScan = { ...scan, clientUuid: crypto.randomUUID(), scannedAt: new Date().toISOString(), state: 'pending' }
  await offlineDb.transaction('rw', offlineDb.expected, offlineDb.scanQueue, async () => {
    await offlineDb.scanQueue.add(queued)
    await markExpected(queued)
  })
  void syncScans()
  return queued
}

async function markExpected(s: { opnameId: number; locationId: number; tag: string; result: ScanResult }) {
  await offlineDb.expected.where({ opnameId: s.opnameId, locationId: s.locationId, tagKey: tagKey(s.tag) })
    .modify({ lastResult: s.result })
}

export type SyncOutcome = 'done' | 'offline' | 'signIn'

let running: Promise<SyncOutcome> | undefined

/**
 * Sends every pending scan, oldest first. A scan leaves the phone only when the server has confirmed it (NFR-REL-04);
 * one the server will never store is kept as rejected for the user to see. Runs once at a time.
 */
export function syncScans(): Promise<SyncOutcome> {
  running ??= send().finally(() => (running = undefined))
  return running
}

async function send(): Promise<SyncOutcome> {
  if (!navigator.onLine) return 'offline'
  const pending = await offlineDb.scanQueue.where({ state: 'pending' }).sortBy('scannedAt')
  const byOpname = new Map<number, QueuedScan[]>()
  for (const s of pending) byOpname.set(s.opnameId, [...(byOpname.get(s.opnameId) ?? []), s])
  for (const [opnameId, scans] of byOpname) {
    for (let i = 0; i < scans.length; i += BATCH) {
      const batch = scans.slice(i, i + BATCH)
      let receipt
      try {
        receipt = await submitScans(opnameId, { scans: await Promise.all(batch.map(toRequest)) })
      }
      catch (e) {
        if (!(e instanceof ApiError)) return 'offline' // the request never got an answer: try again later
        if (e.problem.status === 401) return 'signIn'
        if (e.problem.status >= 500) return 'offline'
        // The server refused the batch as a whole; it would refuse it again.
        await offlineDb.scanQueue.bulkUpdate(batch.map((s) => ({ key: s.clientUuid, changes: { state: 'rejected' as const, error: e.problem.code ?? e.problem.detail } })))
        continue
      }
      await offlineDb.transaction('rw', offlineDb.scanQueue, async () => {
        await offlineDb.scanQueue.bulkDelete(receipt.accepted ?? [])
        await offlineDb.scanQueue.bulkUpdate((receipt.rejected ?? []).map((r) => ({
          key: r.clientUuid!,
          changes: { state: 'rejected' as const, error: r.code },
        })))
      })
    }
  }
  return 'done'
}

async function toRequest(s: QueuedScan): Promise<ScanRequest> {
  return {
    clientUuid: s.clientUuid,
    locationId: s.locationId,
    tag: s.tag,
    result: s.result,
    note: s.note,
    photo: s.photo ? await base64(s.photo) : undefined,
    photoType: s.photo?.type || undefined,
    scannedAt: s.scannedAt,
  }
}

function base64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result).replace(/^data:[^,]*,/, ''))
    reader.onerror = () => reject(reader.error)
    reader.readAsDataURL(blob)
  })
}

/** A Dexie query that re-renders when its tables change; {@code deps} say when to run a new query. */
export function useLive<T>(query: () => Promise<T>, deps: unknown[]): T | undefined {
  const key = JSON.stringify(deps)
  const [state, setState] = useState<{ key: string; value?: T }>()
  const run = useRef(query)
  useEffect(() => {
    run.current = query
  })
  useEffect(() => {
    const sub = liveQuery(() => run.current()).subscribe({
      next: (value) => setState({ key, value }),
      error: () => setState({ key }),
    })
    return () => sub.unsubscribe()
  }, [key])
  return state?.key === key ? state.value : undefined
}

/** Pending and rejected scans on this phone. */
export function useOutbox(opnameId?: number) {
  return useLive(async () => {
    const all = opnameId == null ? await offlineDb.scanQueue.toArray() : await offlineDb.scanQueue.where({ opnameId }).toArray()
    return { pending: all.filter((s) => s.state === 'pending').length, rejected: all.filter((s) => s.state === 'rejected') }
  }, [opnameId]) ?? { pending: 0, rejected: [] as QueuedScan[] }
}

/**
 * Syncs when the page opens, when the connection comes back, and every minute while scans wait. iOS has no
 * background sync, so this only runs while the app is open (FR-AUD-04).
 */
export function useAutoSync(onOutcome: (o: SyncOutcome) => void) {
  const callback = useRef(onOutcome)
  useEffect(() => {
    callback.current = onOutcome
  })
  useEffect(() => {
    const run = () => void syncScans().then((o) => callback.current(o))
    run()
    window.addEventListener('online', run)
    const timer = window.setInterval(run, 60_000)
    return () => {
      window.removeEventListener('online', run)
      window.clearInterval(timer)
    }
  }, [])
}
