import { useState, useEffect } from 'react'
import { supabase } from '../supabaseClient'

function timeAgo(isoTimestamp) {
    const minutes = Math.floor((Date.now() - new Date(isoTimestamp).getTime()) / 60000)
    if (minutes < 1) return 'just now'
    if (minutes < 60) return `${minutes}m ago`
    if (minutes < 1440) return `${Math.floor(minutes / 60)}h ago`
    return `${Math.floor(minutes / 1440)}d ago`
}

function verificationLabel(level) {
    switch (level) {
        case 'officially_verified': return 'OFFICIALLY VERIFIED'
        case 'community_verified': return 'COMMUNITY VERIFIED'
        case 'evidence_verified': return 'EVIDENCE VERIFIED'
        default: return 'UNVERIFIED'
    }
}

export default function IncidentReportModal({ incident, onClose, onResolve, isResolving }) {
    const [reports, setReports] = useState([])
    const [isLoading, setIsLoading] = useState(true)
    const [errorText, setErrorText] = useState(null)
    const [zoomedImageUrl, setZoomedImageUrl] = useState(null)

    useEffect(() => {
        async function loadReports() {
            const { data, error } = await supabase
                .from('reports')
                .select('*, profiles(full_name)')
                .eq('cluster_id', incident.id)
                .order('created_at', { ascending: true })

            if (error) setErrorText(error.message)
            else setReports(data)
            setIsLoading(false)
        }
        loadReports()
    }, [incident.id])

    return (
        <div style={styles.overlay} onClick={onClose}>
            <div style={styles.modal} onClick={(e) => e.stopPropagation()}>
                <div style={styles.header}>
                    <div>
                        <h2 style={styles.title}>
                            {incident.severity.charAt(0).toUpperCase() + incident.severity.slice(1)}{' '}
                            {incident.emergency_type.charAt(0).toUpperCase() + incident.emergency_type.slice(1)}
                        </h2>
                        <span style={styles.badge}>{verificationLabel(incident.verification_level)}</span>
                    </div>
                    <span onClick={onClose} style={styles.closeX}>✕</span>
                </div>

                <div style={styles.statGrid}>
                    <div>
                        <p style={styles.statLabel}>CONFIDENCE SCORE</p>
                        <p style={styles.statValue}>{(incident.confidence_score * 100).toFixed(0)}%</p>
                    </div>
                    <div>
                        <p style={styles.statLabel}>TOTAL REPORTS</p>
                        <p style={styles.statValue}>{incident.report_count}</p>
                    </div>
                    <div>
                        <p style={styles.statLabel}>FIRST REPORTED</p>
                        <p style={styles.statValue}>{timeAgo(incident.created_at)}</p>
                    </div>
                    <div>
                        <p style={styles.statLabel}>LOCATION</p>
                        <p style={styles.statValue}>
                            {incident.latitude.toFixed(4)}, {incident.longitude.toFixed(4)}
                        </p>
                    </div>
                </div>

                <hr style={styles.divider} />

                <h3 style={styles.sectionTitle}>Individual Reports</h3>

                {isLoading && <p style={styles.emptyText}>Loading reports...</p>}
                {errorText && <p style={styles.error}>{errorText}</p>}
                {!isLoading && reports.length === 0 && (
                    <p style={styles.emptyText}>No individual reports found for this incident.</p>
                )}

                <div style={styles.reportList}>
                    {reports.map((report) => (
                        <div key={report.id} style={styles.reportCard}>
                            <div style={styles.reportHeader}>
                <span style={styles.reporterName}>
                  {report.profiles?.full_name || 'Anonymous reporter'}
                </span>
                                <span style={styles.reportTime}>{timeAgo(report.created_at)}</span>
                            </div>
                            <p style={styles.reportSeverity}>Severity: {report.severity}</p>
                            {report.description && (
                                <p style={styles.reportDescription}>{report.description}</p>
                            )}
                            {report.media_urls && report.media_urls.length > 0 && (
                                <div style={styles.mediaRow}>
                                    {report.media_urls.map((url, i) => {
                                        const isVideo = /\.(mp4|mov|webm|m4v)$/i.test(url)
                                        return isVideo ? (
                                            <video
                                                key={i}
                                                src={url}
                                                controls
                                                style={styles.mediaVideo}
                                            />
                                        ) : (
                                            <img
                                                key={i}
                                                src={url}
                                                alt="Report evidence"
                                                style={styles.mediaThumb}
                                                onClick={() => setZoomedImageUrl(url)}
                                            />
                                        )
                                    })}
                                </div>
                            )}
                        </div>
                    ))}
                </div>

                {onResolve && (
                    <button
                        onClick={() => onResolve(incident.id)}
                        disabled={isResolving}
                        style={styles.resolveButtonInModal}
                    >
                        {isResolving ? 'Resolving...' : 'Confirm / Close Incident'}
                    </button>
                )}
            </div>

            {zoomedImageUrl && (
                <div style={styles.lightboxOverlay} onClick={() => setZoomedImageUrl(null)}>
                    <span style={styles.lightboxClose} onClick={() => setZoomedImageUrl(null)}>✕</span>
                    <img src={zoomedImageUrl} alt="Zoomed evidence" style={styles.lightboxImage} />
                </div>
            )}
        </div>
    )
}

const styles = {
    overlay: {
        position: 'fixed',
        top: 0,
        left: 0,
        right: 0,
        bottom: 0,
        backgroundColor: 'rgba(0,0,0,0.5)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 2000,
    },
    modal: {
        backgroundColor: '#fff',
        borderRadius: '16px',
        padding: '24px',
        width: '520px',
        maxHeight: '80vh',
        overflowY: 'auto',
        boxShadow: '0 8px 30px rgba(0,0,0,0.2)',
    },
    header: { display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' },
    title: { margin: 0, color: '#212121' },
    badge: {
        display: 'inline-block',
        marginTop: '6px',
        backgroundColor: '#9E9E9E',
        color: '#fff',
        fontSize: '11px',
        fontWeight: 700,
        padding: '3px 8px',
        borderRadius: '4px',
    },
    closeX: { cursor: 'pointer', color: '#9E9E9E', fontSize: '18px' },
    statGrid: {
        display: 'grid',
        gridTemplateColumns: '1fr 1fr',
        gap: '16px',
        marginTop: '20px',
    },
    statLabel: { fontSize: '10px', color: '#9E9E9E', fontWeight: 700, margin: 0 },
    statValue: { fontSize: '15px', fontWeight: 700, color: '#212121', margin: '2px 0 0 0' },
    divider: { border: 'none', borderTop: '1px solid #EEEEEE', margin: '20px 0' },
    sectionTitle: { margin: '0 0 12px 0', color: '#212121' },
    reportList: { display: 'flex', flexDirection: 'column', gap: '12px' },
    reportCard: {
        backgroundColor: '#FAFAFA',
        borderRadius: '10px',
        padding: '12px',
    },
    reportHeader: { display: 'flex', justifyContent: 'space-between' },
    reporterName: { fontWeight: 700, color: '#212121', fontSize: '13px' },
    reportTime: { fontSize: '12px', color: '#9E9E9E' },
    reportSeverity: { margin: '4px 0 0 0', fontSize: '12px', color: '#757575' },
    reportDescription: { margin: '6px 0 0 0', fontSize: '13px', color: '#424242' },
    mediaRow: { display: 'flex', gap: '8px', marginTop: '8px', flexWrap: 'wrap' },
    mediaThumb: { width: '80px', height: '80px', objectFit: 'cover', borderRadius: '8px', cursor: 'pointer' },
    mediaVideo: { width: '220px', height: '140px', borderRadius: '8px', backgroundColor: '#000' },
    resolveButtonInModal: {
        width: '100%',
        marginTop: '20px',
        padding: '12px',
        borderRadius: '8px',
        border: 'none',
        backgroundColor: '#D32F2F',
        color: '#fff',
        fontWeight: 700,
        cursor: 'pointer',
    },
    lightboxOverlay: {
        position: 'fixed',
        top: 0,
        left: 0,
        right: 0,
        bottom: 0,
        backgroundColor: 'rgba(0,0,0,0.85)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 3000,
    },
    lightboxClose: {
        position: 'absolute',
        top: '24px',
        right: '32px',
        color: '#fff',
        fontSize: '28px',
        cursor: 'pointer',
    },
    lightboxImage: {
        maxWidth: '90vw',
        maxHeight: '90vh',
        borderRadius: '8px',
    },
    error: { color: '#D32F2F', fontSize: '13px' },
    emptyText: { color: '#9E9E9E', fontSize: '14px' },
}