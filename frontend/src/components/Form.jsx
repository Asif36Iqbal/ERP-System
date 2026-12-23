import { useId, useState } from 'react'
import { useAction } from '../lib/hooks'
import { Lookup } from './Lookup'
import { Button, ErrorBox, Modal } from './ui'

export function Field({ label, error, hint, required, full, children }) {
  const id = useId()
  return (
    <div className={full ? 'field field-full' : 'field'}>
      <label htmlFor={id}>{label}{required && <span aria-hidden="true"> *</span>}</label>
      {children({ id, required, 'aria-invalid': Boolean(error), 'aria-describedby': error || hint ? `${id}-note` : undefined })}
      {(error || hint) && <small id={`${id}-note`} className={error ? 'field-error' : 'muted'}>{error ?? hint}</small>}
    </div>
  )
}

function Input({ field: f, value, set, all, control }) {
  const common = { ...control, name: f.name, value: value ?? '', onChange: (e) => set(e.target.value) }
  switch (f.type) {
    case 'select':
      return (
        <select {...common}>
          <option value="">{f.placeholder ?? 'Choose…'}</option>
          {f.options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      )
    case 'textarea':
      return <textarea {...common} rows={3} maxLength={f.maxLength} />
    case 'lookup':
      return (
        <Lookup {...control} {...f.lookup} text={all[`${f.name}Text`]}
          onChange={(o) => set(o?.id ?? null, { [`${f.name}Text`]: o ? (f.lookup.optionLabel ?? ((x) => x.name))(o) : '' }, o)} />
      )
    case 'number':
      return <input {...common} type="number" step={f.step ?? 'any'} min={f.signed ? undefined : (f.min ?? 0)} max={f.max} />
    default:
      return <input {...common} type={f.type ?? 'text'} maxLength={f.maxLength} autoComplete={f.autoComplete ?? 'off'} />
  }
}

/** A form built from field descriptions. Empty inputs are sent as null. */
export function RecordForm({ fields, initial, submit, submitLabel = 'Save', onCancel, success = 'Saved', onDone, extra }) {
  const [values, setValues] = useState(initial ?? {})
  const save = useAction(submit, { success, onSuccess: onDone, silent: true })
  const errors = save.error?.fields ?? {}
  const shown = fields.filter((f) => !f.when || f.when(values))

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        const out = {}
        for (const f of fields) {
          const v = shown.includes(f) ? values[f.name] : null
          out[f.name] = f.type === 'checkbox' ? Boolean(v) : v === '' || v === undefined ? null : v
        }
        save.mutate(out)
      }}>
      {save.isError && <ErrorBox error={save.error} />}
      <div className="form-grid">
        {shown.map((f) =>
          f.type === 'checkbox' ? (
            <label key={f.name} className="check">
              <input type="checkbox" checked={Boolean(values[f.name])}
                onChange={(e) => setValues({ ...values, [f.name]: e.target.checked })} />
              {f.label}
            </label>
          ) : (
            <Field key={f.name} label={f.label} hint={f.hint} required={f.required} full={f.full} error={errors[f.name]}>
              {(control) => (
                <Input field={f} control={control} value={values[f.name]} all={values}
                  set={(v, more, record) => setValues((old) => ({ ...old, ...more, [f.name]: v, ...f.fill?.(record ?? v) }))} />
              )}
            </Field>
          ),
        )}
      </div>
      {extra?.(values, setValues)}
      <div className="form-foot">
        {onCancel && <Button onClick={onCancel}>Cancel</Button>}
        <Button type="submit" variant="primary" busy={save.isPending}>{submitLabel}</Button>
      </div>
    </form>
  )
}

export const FormModal = ({ title, onClose, wide, ...form }) => (
  <Modal title={title} onClose={onClose} wide={wide}>
    <RecordForm {...form} onCancel={onClose} onDone={(...args) => { onClose(); form.onDone?.(...args) }} />
  </Modal>
)
