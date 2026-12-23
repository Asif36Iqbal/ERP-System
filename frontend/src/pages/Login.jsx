import { useMutation } from '@tanstack/react-query'
import { Field } from '../components/Form'
import { Button, ErrorBox } from '../components/ui'
import { login } from '../lib/api'

export default function Login({ onSignedIn }) {
  const signIn = useMutation({
    mutationFn: (form) => login(form.get('username'), form.get('password')),
    onSuccess: onSignedIn,
  })
  return (
    <div className="center">
      <form className="card login" onSubmit={(e) => { e.preventDefault(); signIn.mutate(new FormData(e.currentTarget)) }}>
        <h1>Sign in</h1>
        {signIn.isError && <ErrorBox error={signIn.error} />}
        <Field label="User name">{(c) => <input {...c} name="username" autoComplete="username" autoFocus required />}</Field>
        <Field label="Password">{(c) => <input {...c} name="password" type="password" autoComplete="current-password" required />}</Field>
        <Button type="submit" variant="primary" busy={signIn.isPending}>Sign in</Button>
      </form>
    </div>
  )
}
