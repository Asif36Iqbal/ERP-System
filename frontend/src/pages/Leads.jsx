import { useState } from 'react'
import { FormModal } from '../components/Form'
import { Button, Card, ConfirmButton, ErrorBox, Loaded, Loading, Modal, Page } from '../components/ui'
import { api } from '../lib/api'
import { date, dateTime, isoDate, label, options, useMoney } from '../lib/format'
import { useAction, useDebounced, useGet } from '../lib/hooks'
import { useSession } from '../lib/session'

const STAGES = ['NEW', 'CONTACTED', 'QUALIFIED', 'PROPOSAL', 'WON', 'LOST']

export function Leads() {
  const { can } = useSession()
  const money = useMoney()
  const [text, setText] = useState('')
  const q = useDebounced(text)
  const query = useGet('/leads', { q }, { placeholderData: (previous) => previous })
  const owners = useGet('/users/options')
  const [editing, setEditing] = useState(null)
  const [openId, setOpenId] = useState(null)
  const [over, setOver] = useState(null)
  const move = useAction(({ id, stage }) => api.put(`/leads/${id}/stage`, { stage }))
  const writable = can('CRM_WRITE')
  const leads = query.data ?? []
  const open = leads.find((l) => l.id === openId)

  return (
    <Page title="Leads" actions={writable && <Button variant="primary" onClick={() => setEditing({ stage: 'NEW', estimatedValue: 0 })}>New lead</Button>}>
      <div className="toolbar">
        <input type="search" placeholder="Search title or company" aria-label="Search leads" value={text} onChange={(e) => setText(e.target.value)} />
      </div>
      {query.isError ? <ErrorBox error={query.error} /> : !query.data ? <Loading /> : (
        <div className="board">
          {STAGES.map((stage) => {
            const cards = leads.filter((l) => l.stage === stage)
            return (
              <section key={stage} className={over === stage ? 'column over' : 'column'} aria-label={label(stage)}
                onDragOver={(e) => { if (writable) { e.preventDefault(); setOver(stage) } }}
                onDragLeave={() => setOver(null)}
                onDrop={(e) => {
                  setOver(null)
                  const lead = leads.find((l) => String(l.id) === e.dataTransfer.getData('text/plain'))
                  if (lead && lead.stage !== stage) move.mutate({ id: lead.id, stage })
                }}>
                <header>
                  <h2>{label(stage)} <span className="muted">{cards.length}</span></h2>
                  <span className="muted">{money(cards.reduce((s, l) => s + l.estimatedValue, 0), true)}</span>
                </header>
                {cards.map((l) => (
                  <button key={l.id} type="button" className="lead" draggable={writable}
                    onDragStart={(e) => e.dataTransfer.setData('text/plain', String(l.id))} onClick={() => setOpenId(l.id)}>
                    <strong>{l.title}</strong>
                    <span>{l.company}</span>
                    <span className="lead-foot">
                      <span>{money(l.estimatedValue, true)}</span>
                      {l.expectedClose && <span className={l.expectedClose < isoDate() && !['WON', 'LOST'].includes(stage) ? 'late' : 'muted'}>{date(l.expectedClose)}</span>}
                    </span>
                  </button>
                ))}
              </section>
            )
          })}
        </div>
      )}
      {open && !editing && <LeadDialog lead={open} writable={writable} move={move} onClose={() => setOpenId(null)} onEdit={() => setEditing(open)} />}
      {editing && (
        <FormModal title={editing.id ? 'Edit lead' : 'New lead'} initial={editing} onClose={() => setEditing(null)}
          submit={(v) => (editing.id ? api.put(`/leads/${editing.id}`, v) : api.post('/leads', v))}
          fields={[
            { name: 'title', label: 'Title', required: true, maxLength: 160 },
            { name: 'company', label: 'Company', required: true, maxLength: 160 },
            { name: 'contactName', label: 'Contact person', maxLength: 120 },
            { name: 'email', label: 'Email', type: 'email', maxLength: 160 },
            { name: 'phone', label: 'Phone', maxLength: 60 },
            { name: 'source', label: 'Source', maxLength: 60 },
            { name: 'stage', label: 'Stage', type: 'select', required: true, options: options(...STAGES) },
            { name: 'estimatedValue', label: 'Estimated value', type: 'number', step: 0.01, required: true },
            { name: 'expectedClose', label: 'Expected close', type: 'date' },
            { name: 'ownerId', label: 'Owner', type: 'select', placeholder: 'Nobody', options: (owners.data ?? []).map((o) => ({ value: o.id, label: o.name })) },
            { name: 'notes', label: 'Notes', type: 'textarea', full: true, maxLength: 2000 },
          ]} />
      )}
    </Page>
  )
}

function LeadDialog({ lead: l, writable, move, onClose, onEdit }) {
  const money = useMoney()
  const activities = useGet(`/leads/${l.id}/activities`)
  const [type, setType] = useState('CALL')
  const [note, setNote] = useState('')
  const add = useAction(() => api.post(`/leads/${l.id}/activities`, { type, note }), { onSuccess: () => setNote('') })
  const convert = useAction(() => api.post(`/leads/${l.id}/convert`), { success: `${l.company} is now a customer` })
  const remove = useAction(() => api.delete(`/leads/${l.id}`), { success: 'Lead deleted', onSuccess: onClose })
  return (
    <Modal wide title={l.title} onClose={onClose}>
      <p>
        <strong>{l.company}</strong> · {money(l.estimatedValue)}
        {l.contactName && ` · ${l.contactName}`}{l.email && <> · <a href={`mailto:${l.email}`}>{l.email}</a></>}{l.phone && ` · ${l.phone}`}
        {l.ownerName && <span className="muted"> · owned by {l.ownerName}</span>}
      </p>
      {l.notes && <p className="pre">{l.notes}</p>}
      {writable && (
        <div className="toolbar">
          <label>Stage{' '}
            <select value={l.stage} disabled={move.isPending} onChange={(e) => move.mutate({ id: l.id, stage: e.target.value })}>
              {options(...STAGES).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <Button onClick={onEdit}>Edit</Button>
          {!l.customerId && (
            <ConfirmButton variant="primary" action={convert} question={`Make ${l.company} a customer?`} detail="The lead is marked as won." confirm="Create customer">
              Convert to customer
            </ConfirmButton>
          )}
          <ConfirmButton variant="danger" action={remove} question="Delete this lead?" detail="Its activities are deleted too." confirm="Delete lead">Delete</ConfirmButton>
        </div>
      )}
      <Card title="Activity">
        {writable && (
          <form className="toolbar" onSubmit={(e) => { e.preventDefault(); add.mutate() }}>
            <select aria-label="Type of activity" value={type} onChange={(e) => setType(e.target.value)}>
              {options('CALL', 'EMAIL', 'MEETING', 'NOTE').map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
            <input className="grow" required maxLength={1000} aria-label="What happened" placeholder="What happened?" value={note} onChange={(e) => setNote(e.target.value)} />
            <Button type="submit" busy={add.isPending}>Add</Button>
          </form>
        )}
        <Loaded query={activities}>
          {(rows) => (rows.length ? (
            <ul className="timeline">
              {rows.map((a) => <li key={a.id}><strong>{label(a.type)}</strong> {a.note}<small className="muted">{dateTime(a.createdAt)} by {a.createdBy}</small></li>)}
            </ul>
          ) : <div className="empty">No activity yet</div>)}
        </Loaded>
      </Card>
    </Modal>
  )
}
