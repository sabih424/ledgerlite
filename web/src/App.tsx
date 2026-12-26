import { useCallback, useEffect, useState } from 'react'
import { api, type Category, type MonthSummary, type Page, type Txn } from './api'
import { ImportPanel } from './components/ImportPanel'
import { SummaryTable } from './components/SummaryTable'
import { TransactionTable } from './components/TransactionTable'
import { shiftMonth } from './money'

type Filter = { kind: 'all' } | { kind: 'uncategorized' } | { kind: 'category'; id: number }

// Local time: toISOString() is UTC, so on the last evening of a month it would open the next one.
const thisMonth = () => {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}
const message = (e: unknown) => (e instanceof Error ? e.message : String(e))

export default function App({ initialMonth = thisMonth() }: { initialMonth?: string }) {
  const [month, setMonth] = useState(initialMonth)
  const [categories, setCategories] = useState<Category[]>([])
  const [summary, setSummary] = useState<MonthSummary | null>(null)
  const [txns, setTxns] = useState<Page<Txn> | null>(null)
  const [filter, setFilter] = useState<Filter>({ kind: 'all' })
  const [page, setPage] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const opts = filter.kind === 'uncategorized' ? { uncategorized: true, page }
        : filter.kind === 'category' ? { categoryId: filter.id, page } : { page }
      const [s, t] = await Promise.all([api.summary(month), api.transactions(month, opts)])
      setSummary(s)
      setTxns(t)
      setError(null)
    } catch (e) {
      setError(`Could not load data: ${message(e)}`)
    }
  }, [month, filter, page])

  useEffect(() => { void load() }, [load])
  useEffect(() => {
    api.categories().then(setCategories).catch((e) => setError(`Could not load data: ${message(e)}`))
  }, [])

  const changeMonth = (delta: number) => { setMonth((m) => shiftMonth(m, delta)); setPage(0) }
  const changeFilter = (f: Filter) => { setFilter(f); setPage(0) }

  const recategorize = async (txnId: number, categoryId: number | null) => {
    try {
      await api.recategorize(txnId, categoryId)
      await load()
    } catch (e) {
      setError(`Could not change the category: ${message(e)}`)
    }
  }

  const applyRules = async () => {
    try {
      const { updated } = await api.applyRules()
      setNotice(`Rules categorized ${updated} transaction${updated === 1 ? '' : 's'}.`)
      await load()
    } catch (e) {
      setError(`Could not re-run the rules: ${message(e)}`)
    }
  }

  const filterLabel = filter.kind === 'all' ? 'All transactions'
    : filter.kind === 'uncategorized' ? 'Uncategorized'
    : categories.find((c) => c.id === filter.id)?.name ?? 'Category'

  return (
    <main>
      <header>
        <h1>LedgerLite</h1>
        <div className="month">
          <button aria-label="Previous month" onClick={() => changeMonth(-1)}>‹</button>
          <h2>{month}</h2>
          <button aria-label="Next month" onClick={() => changeMonth(1)}>›</button>
        </div>
      </header>

      {error && <p role="alert" className="warn">{error}</p>}
      <ImportPanel onImported={() => void load()} />

      {summary && (
        <SummaryTable summary={summary}
          onSetBudget={async (id, cents) => { await api.setBudget(month, id, cents); await load() }}
          onSelectCategory={(id) => changeFilter({ kind: 'category', id })} />
      )}

      <div className="filters">
        <h3>{filterLabel}</h3>
        <button onClick={() => changeFilter({ kind: 'all' })}>All</button>
        <button onClick={() => changeFilter({ kind: 'uncategorized' })}>Uncategorized</button>
        <button onClick={() => void applyRules()}>Re-run rules</button>
        {notice && <span role="status">{notice}</span>}
      </div>
      {txns && (
        <TransactionTable page={txns} categories={categories}
          onRecategorize={(id, c) => void recategorize(id, c)} onPage={setPage} />
      )}
    </main>
  )
}
