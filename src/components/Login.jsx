import { useState } from 'react'
import { supabase } from '../supabaseClient'

function LogoIcon() {
    return (
        <svg width="40" height="40" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
            <defs>
                <linearGradient id="pinGradientLogin" x1="0" y1="0" x2="24" y2="24" gradientUnits="userSpaceOnUse">
                    <stop offset="0%" stopColor="#6C7CF5" />
                    <stop offset="100%" stopColor="#8B3BF5" />
                </linearGradient>
            </defs>
            <path
                d="M12 2C7.58 2 4 5.58 4 10C4 15.5 12 22 12 22C12 22 20 15.5 20 10C20 5.58 16.42 2 12 2Z"
                fill="url(#pinGradientLogin)"
            />
            <path
                d="M12 6.5V13.5M8.5 10H15.5"
                stroke="#fff"
                strokeWidth="2.2"
                strokeLinecap="round"
            />
        </svg>
    )
}

export default function Login({ onLoginSuccess }) {
    const [email, setEmail] = useState('')
    const [password, setPassword] = useState('')
    const [errorText, setErrorText] = useState(null)
    const [isLoading, setIsLoading] = useState(false)

    async function handleLogin(e) {
        e.preventDefault()
        setIsLoading(true)
        setErrorText(null)

        try {
            const { data: authData, error: authError } = await supabase.auth.signInWithPassword({
                email,
                password,
            })

            if (authError) {
                setErrorText(authError.message)
                setIsLoading(false)
                return
            }

            const userId = authData.user.id

            const { data: profile, error: profileError } = await supabase
                .from('profiles')
                .select('role, agency_name')
                .eq('id', userId)
                .single()

            if (profileError || !profile) {
                setErrorText('Could not verify account role.')
                await supabase.auth.signOut()
                setIsLoading(false)
                return
            }

            if (profile.role !== 'official_agency') {
                setErrorText('This dashboard is only available to official agency accounts.')
                await supabase.auth.signOut()
                setIsLoading(false)
                return
            }

            onLoginSuccess({ userId, agencyName: profile.agency_name })
        } catch (err) {
            setErrorText(err.message)
        } finally {
            setIsLoading(false)
        }
    }

    return (
        <div style={styles.wrapper}>
            <div style={styles.card}>
                <div style={styles.logoRow}>
                    <LogoIcon />
                </div>
                <h1 style={styles.title}>Ermergensee</h1>
                <p style={styles.subtitle}>Official Agency Dashboard</p>

                <form onSubmit={handleLogin} style={styles.form}>
                    <label style={styles.label}>Email</label>
                    <input
                        type="email"
                        placeholder="you@agency.gov.gh"
                        value={email}
                        onChange={(e) => setEmail(e.target.value)}
                        style={styles.input}
                        required
                    />

                    <label style={styles.label}>Password</label>
                    <input
                        type="password"
                        placeholder="••••••••••"
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        style={styles.input}
                        required
                    />

                    {errorText && <p style={styles.error}>{errorText}</p>}

                    <button type="submit" disabled={isLoading} style={styles.button}>
                        {isLoading ? 'Signing in…' : 'Sign In'}
                    </button>
                </form>

                <p style={styles.footerNote}>
                    Restricted access — for verified emergency response agencies only.
                </p>
            </div>
        </div>
    )
}

const styles = {
    wrapper: {
        display: 'flex',
        justifyContent: 'center',
        alignItems: 'center',
        height: '100vh',
        width: '100%',
        background: 'linear-gradient(135deg, #F4F5FF 0%, #F9F4FF 50%, #FFF5F8 100%)',
        fontFamily: 'system-ui, sans-serif',
    },
    card: {
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        width: '380px',
        padding: '40px 36px',
        backgroundColor: '#fff',
        borderRadius: '20px',
        boxShadow: '0 8px 30px rgba(108, 60, 245, 0.12), 0 2px 8px rgba(0,0,0,0.04)',
    },
    logoRow: {
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        width: '64px',
        height: '64px',
        borderRadius: '16px',
        backgroundColor: '#F4F3FF',
        marginBottom: '16px',
    },
    title: {
        margin: 0,
        fontWeight: 800,
        fontSize: '26px',
        color: '#1A1A2E',
        letterSpacing: '-0.5px',
    },
    subtitle: {
        marginTop: '4px',
        marginBottom: '28px',
        color: '#8A8A9E',
        fontSize: '14px',
    },
    form: {
        display: 'flex',
        flexDirection: 'column',
        width: '100%',
    },
    label: {
        fontSize: '12px',
        fontWeight: 600,
        color: '#616161',
        marginBottom: '6px',
    },
    input: {
        padding: '12px 14px',
        marginBottom: '16px',
        borderRadius: '10px',
        border: '1px solid #E5E4E7',
        fontSize: '14px',
        backgroundColor: '#FAFAFB',
        outline: 'none',
        boxSizing: 'border-box',
    },
    button: {
        padding: '13px',
        marginTop: '4px',
        borderRadius: '10px',
        border: 'none',
        background: 'linear-gradient(135deg, #6C7CF5 0%, #8B3BF5 100%)',
        color: '#fff',
        fontWeight: 700,
        fontSize: '14px',
        cursor: 'pointer',
        boxShadow: '0 4px 14px rgba(139, 59, 245, 0.3)',
    },
    error: {
        color: '#D32F2F',
        fontSize: '13px',
        marginTop: '-6px',
        marginBottom: '12px',
    },
    footerNote: {
        marginTop: '24px',
        fontSize: '11px',
        color: '#B0B0BE',
        textAlign: 'center',
        lineHeight: '1.5',
    },
}