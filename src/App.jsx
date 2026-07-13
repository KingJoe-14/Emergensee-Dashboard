import { useState } from 'react'
import Login from './components/Login'
import Dashboard from './components/Dashboard'

function App() {
    const [session, setSession] = useState(null)

    if (!session) {
        return <Login onLoginSuccess={(data) => setSession(data)} />
    }

    return <Dashboard userId={session.userId} agencyName={session.agencyName} />
}

export default App