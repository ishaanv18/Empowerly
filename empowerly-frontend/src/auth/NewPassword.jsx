import PasswordField from './PasswordField'

// Mirrors the server's rule. Its own validation messages never reach the browser, so check here first.
const RULES = [
  ['8 characters or more', (p) => p.length >= 8],
  ['An upper-case letter', (p) => /[A-Z]/.test(p)],
  ['A lower-case letter', (p) => /[a-z]/.test(p)],
  ['A number', (p) => /\d/.test(p)],
  ['One of @ $ ! % * ? &', (p) => /[@$!%*?&]/.test(p)],
]
export const badSymbol = (p) => !/^[A-Za-z\d@$!%*?&]*$/.test(p)
/** From 0 to 1; 1 means the server will accept it. */
export const strength = (p) => (badSymbol(p) ? 0 : RULES.filter(([, ok]) => ok(p)).length / RULES.length)

export default function NewPassword({ label = 'Password', ...rest }) {
  return (
    <>
      <PasswordField label={label} autoComplete="new-password" required error={badSymbol(rest.value) && 'Only letters, numbers and @ $ ! % * ? & are accepted.'} {...rest} />
      <ul className="ticks rules">{RULES.map(([t, ok]) => <li key={t} className={ok(rest.value) ? 'done' : ''}>{t}</li>)}</ul>
    </>
  )
}
