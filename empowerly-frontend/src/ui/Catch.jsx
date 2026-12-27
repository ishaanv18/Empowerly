import { Component } from 'react'

/** Keeps a failure in one part of the page from blanking the rest. */
export default class Catch extends Component {
  state = { broken: false }
  static getDerivedStateFromError() {
    return { broken: true }
  }
  componentDidCatch(error) {
    console.error(error)
  }
  render() {
    if (!this.state.broken) return this.props.children
    if (this.props.quiet) return null
    return (
      <div className="form-error" role="alert" style={{ margin: 24 }}>
        <p>Something on this page broke. Reload to try again.</p>
        <button type="button" className="btn quiet small" style={{ marginTop: 12 }} onClick={() => location.reload()}>Reload</button>
      </div>
    )
  }
}
