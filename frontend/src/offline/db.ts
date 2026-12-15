import Dexie, { type EntityTable } from 'dexie'

/** Expected asset for the auditor's location, cached when the opname is opened (FR-AUD-06). */
export interface ExpectedAsset {
  opnameId: string
  tag: string
  name: string
  serial?: string
  locationId: string
  holderName?: string
}

/** A scan waiting for the server. Deleted only after the server confirms it (NFR-REL-04). */
export interface QueuedScan {
  clientUuid: string // idempotency key (FR-AUD-05)
  opnameId: string
  tag: string
  result: 'FOUND' | 'MISSING' | 'WRONG_LOCATION' | 'DAMAGED' | 'NOT_REGISTERED' | 'SERIAL_DIFFERS'
  note?: string
  photo?: Blob
  scannedAt: string
}

export const offlineDb = new Dexie('assethub-offline') as Dexie & {
  expected: EntityTable<ExpectedAsset>
  scanQueue: EntityTable<QueuedScan, 'clientUuid'>
}

offlineDb.version(1).stores({
  expected: '[opnameId+tag], opnameId',
  scanQueue: 'clientUuid, opnameId',
})
