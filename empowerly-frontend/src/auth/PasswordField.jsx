import { useState } from 'react'
import { Eye, EyeOff } from 'lucide-react'
import { Field } from '../ui'

export default function PasswordField(props) {
  const [show, setShow] = useState(false)
  return (
    <div className="password">
      <Field type={show ? 'text' : 'password'} {...props} />
      <button type="button" className="icon-btn" aria-label={show ? 'Hide password' : 'Show password'} onClick={() => setShow(!show)}>
        {show ? <EyeOff size={18} /> : <Eye size={18} />}
      </button>
    </div>
  )
}
