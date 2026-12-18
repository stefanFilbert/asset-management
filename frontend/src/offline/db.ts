import Dexie, { type EntityTable, type Table } from 'dexie'
import type { MyOpnameView, ScanRequestResult } from '@/api/generated/openAPIDefinition.schemas'

export type ScanResult = ScanRequestResult

/** An opname the user may scan in, kept so the scan page opens without a connection. */
export type CachedOpname = MyOpnameView & { id: number; cachedAt: string }

/** Expected asset for one opname location, cached when the location is opened (FR-AUD-06). */
export interface ExpectedAsset {
  opnameId: number
  locationId: number
  tagKey: string // upper-case tag, for lookups whatever the label's case
  tag: string
  name: string
  serial?: string
  locationName?: string
  holderName?: string
  /** Latest result from the server, or from a scan made here and not yet sent. */
  lastResult?: ScanResult
}

/** A scan waiting for the server. Deleted only after the server confirms it (NFR-REL-04). */
export interface QueuedScan {
  clientUuid: string // idempotency key (FR-AUD-05)
  opnameId: number
  locationId: number
  tag: string
  result: ScanResult
  note?: string
  photo?: Blob
  scannedAt: string
  /** 'rejected': the server will never store it (e.g. the opname was closed); kept until the user dismisses it. */
  state: 'pending' | 'rejected'
  error?: string
}

export const offlineDb = new Dexie('assethub-offline') as Dexie & {
  opnames: EntityTable<CachedOpname, 'id'>
  expected: Table<ExpectedAsset, [number, number, string]>
  scanQueue: EntityTable<QueuedScan, 'clientUuid'>
}

offlineDb.version(1).stores({
  opnames: 'id',
  expected: '[opnameId+locationId+tagKey], [opnameId+locationId]',
  scanQueue: 'clientUuid, opnameId, state',
})

/** Scans on this device the server has not confirmed yet. */
export const unsentScans = () => offlineDb.scanQueue.where('state').equals('pending').count()

/** Removes everything cached for the signed-in user, so the next person on a shared phone sees none of it. */
export const clearOfflineData = () =>
  offlineDb.transaction('rw', offlineDb.opnames, offlineDb.expected, offlineDb.scanQueue, () =>
    Promise.all([offlineDb.opnames.clear(), offlineDb.expected.clear(), offlineDb.scanQueue.clear()]),
  )
