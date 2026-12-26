import { useState } from 'react'
import { api, type ImportResult } from '../api'

export function ImportPanel({ onImported }: { onImported: () => void }) {
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [error, setError] = useState<string | null>(null)

  const upload = async (file: File | undefined) => {
    if (!file) return
    setBusy(true)
    setError(null)
    setResult(null)
    try {
      setResult(await api.importCsv(file))
      onImported()
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-label="Import" className="import">
      <label>
        Import bank CSV
        <input type="file" accept=".csv,text/csv" disabled={busy}
          onChange={(e) => {
            const file = e.target.files?.[0]
            e.target.value = '' // otherwise picking the same file again fires no change event
            void upload(file)
          }} />
      </label>
      {busy && <p>Importing…</p>}
      {error && <p role="alert" className="warn">{error}</p>}
      {result && (
        <div role="status">
          <p>
            Added {result.inserted} of {result.rowsTotal} rows
            {result.duplicates > 0 && `, skipped ${result.duplicates} already imported`}
            {result.rejected > 0 && `, rejected ${result.rejected}`}. Auto-categorized {result.categorized}.
          </p>
          {result.errors.length > 0 && (
            <ul className="errors">
              {result.errors.map((e) => <li key={e.line}>Line {e.line}: {e.reason}</li>)}
            </ul>
          )}
        </div>
      )}
    </section>
  )
}
