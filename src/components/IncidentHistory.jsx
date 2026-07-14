import { useState, useEffect } from 'react'
import { supabase } from '../supabaseClient'

function timeAgo(isoTimestamp) {
    const minutes = Math.floor((Date.now() - new Date(isoTimestamp).getTime()) / 60000)
    if (minutes < 1) return 'just now'
    if (minutes < 60) return `${minutes}m ago`
    if (minutes < 1440) return `${Math.floor(minutes / 60)}h ago`
    return `${Math.floor(minutes / 1440)}d ago`
}

export default function IncidentHistory({ userId }) {
    const [archivedIncidents, setArchivedIncidents] = useState([])
    const [errorText, setErrorText] = useState(null)
    const [deletingId, setDeletingId] = useState(null)
    const [confirmingId, setConfirmingId] = useState(null)

    async function loadArchived() {
        const { data, error } = await supabase
            .from('incident_clusters_view')
            .select('*')
            .eq('status', 'archived')
            .order('updated_at', { ascending: false })

        if (error) setErrorText(error.message)
        else setArchivedIncidents(data)
    }

    useEffect(() => {
        loadArchived()
    }, [])

    async function handleDelete(clusterId) {
        setDeletingId(clusterId)
        setErrorText(null)
        try {
            const { data, error } = await supabase.functions.invoke('delete-incident', {
                body: { cluster_id: clusterId, official_id: userId },
            })
            if (error) throw error
            if (data?.error) throw new Error(data.error)
            setConfirmingId(null)
            await loadArchived()
        } catch (err) {
            setErrorText(err.message)
        } finally {
            setDeletingId(null)
        }
    }

    return (
        <div style={styles.wrapper}>
            <h3 style={styles.title}>Resolved Incidents ({archivedIncidents.length})</h3>
            <p style={styles.subtitle}>
                These incidents have already been confirmed/closed. Deleting one removes it permanently —
                the risk zone heat map data it contributed stays intact.
            </p>

            {errorText && <p style={styles.error}>{errorText}</p>}

            {archivedIncidents.length === 0 && (
                <p style={styles.emptyText}>No resolved incidents yet.</p>
            )}

            <div style={styles.list}>
                {archivedIncidents.map((incident) => (
                    <div key={incident.id} style={styles.card}>
                        <div style={styles.cardInfo}>
                            <p style={styles.cardTitle}>
                                {incident.severity.charAt(0).toUpperCase() + incident.severity.slice(1)}{' '}
                                {incident.emergency_type.charAt(0).toUpperCase() + incident.emergency_type.slice(1)}
                            </p>
                            <p style={styles.cardSub}>
                                Resolved {timeAgo(incident.updated_at)} · {incident.report_count} report(s)
                            </p>
                        </div>

                        {confirmingId === incident.id ? (
                            <div style={styles.confirmRow}>
                                <span style={styles.confirmText}>Delete permanently?</span>
                                <button
                                    onClick={() => handleDelete(incident.id)}
                                    disabled={deletingId === incident.id}
                                    style={styles.confirmDeleteButton}
                                >
                                    {deletingId === incident.id ? 'Deleting...' : 'Yes, Delete'}
                                </button>
                                <button onClick={() => setConfirmingId(null)} style={styles.cancelButton}>
                                    Cancel
                                </button>
                            </div>
                        ) : (
                            <button onClick={() => setConfirmingId(incident.id)} style={styles.deleteButton}>
                                Delete
                            </button>
                        )}
                    </div>
                ))}
            </div>
        </div>
    )
}

const styles = {
    wrapper: { padding: '24px', overflowY: 'auto', flex: 1 },
    title: { margin: 0, color: '#212121' },
    subtitle: { color: '#757575', fontSize: '13px', marginTop: '4px', marginBottom: '20px' },
    list: { display: 'flex', flexDirection: 'column', gap: '10px' },
    card: {
        display: 'flex',
        justifyContent: 'space-between',
        alignItems: 'center',
        padding: '14px 16px',
        borderRadius: '10px',
        backgroundColor: '#fff',
        boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
    },
    cardInfo: {},
    cardTitle: { margin: 0, fontWeight: 700, color: '#212121' },
    cardSub: { margin: '2px 0 0 0', fontSize: '13px', color: '#757575' },
    deleteButton: {
        padding: '8px 14px',
        borderRadius: '6px',
        border: 'none',
        backgroundColor: '#FFEBEE',
        color: '#D32F2F',
        fontWeight: 600,
        cursor: 'pointer',
    },
    confirmRow: { display: 'flex', alignItems: 'center', gap: '8px' },
    confirmText: { fontSize: '13px', color: '#D32F2F', fontWeight: 600 },
    confirmDeleteButton: {
        padding: '8px 12px',
        borderRadius: '6px',
        border: 'none',
        backgroundColor: '#D32F2F',
        color: '#fff',
        fontWeight: 600,
        cursor: 'pointer',
    },
    cancelButton: {
        padding: '8px 12px',
        borderRadius: '6px',
        border: 'none',
        backgroundColor: '#F5F5F5',
        color: '#616161',
        cursor: 'pointer',
    },
    error: { color: '#D32F2F', fontSize: '13px' },
    emptyText: { color: '#9E9E9E', fontSize: '14px' },
}