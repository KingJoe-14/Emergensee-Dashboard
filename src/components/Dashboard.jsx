import { useState, useEffect } from 'react'
import { MapContainer, TileLayer, Marker, useMap } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import L from 'leaflet'
import { supabase } from '../supabaseClient'
import SosMonitor from './SosMonitor'
import IncidentHistory from './IncidentHistory'
import IncidentReportModal from './IncidentReportModal'

delete L.Icon.Default.prototype._getIconUrl
L.Icon.Default.mergeOptions({
    iconRetinaUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon-2x.png',
    iconUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon.png',
    shadowUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-shadow.png',
})

const ACCRA_CENTER = [5.6037, -0.187]

function severityLevel(severity) {
    switch (severity) {
        case 'critical': return { label: 'CRITICAL', color: '#D32F2F', tier: 'critical' }
        case 'severe': return { label: 'SEVERE', color: '#F57C00', tier: 'warning' }
        case 'moderate': return { label: 'MODERATE', color: '#F9A825', tier: 'warning' }
        default: return { label: 'MINOR', color: '#2E7D32', tier: 'all' }
    }
}

function timeAgo(isoTimestamp) {
    const minutes = Math.floor((Date.now() - new Date(isoTimestamp).getTime()) / 60000)
    if (minutes < 1) return 'just now'
    if (minutes < 60) return `${minutes}m ago`
    if (minutes < 1440) return `${Math.floor(minutes / 60)}h ago`
    return `${Math.floor(minutes / 1440)}d ago`
}

function MapRecenter({ target }) {
    const map = useMap()
    useEffect(() => {
        if (target) map.setView([target.latitude, target.longitude], 15)
    }, [target, map])
    return null
}

export default function Dashboard({ userId, agencyName }) {
    const [activeTab, setActiveTab] = useState('incidents')
    const [incidents, setIncidents] = useState([])
    const [selectedIncident, setSelectedIncident] = useState(null)
    const [errorText, setErrorText] = useState(null)
    const [isResolving, setIsResolving] = useState(false)
    const [searchQuery, setSearchQuery] = useState('')
    const [severityFilter, setSeverityFilter] = useState('all')
    const [showReportModal, setShowReportModal] = useState(false)

    async function loadIncidents() {
        const { data, error } = await supabase
            .from('incident_clusters_view')
            .select('*')
            .eq('status', 'active')
            .order('created_at', { ascending: false })

        if (error) setErrorText(error.message)
        else setIncidents(data)
    }

    useEffect(() => {
        loadIncidents()
        const channel = supabase
            .channel('incident_clusters_changes')
            .on('postgres_changes', { event: '*', schema: 'public', table: 'incident_clusters' }, () => loadIncidents())
            .subscribe()
        return () => supabase.removeChannel(channel)
    }, [])

    async function handleResolve(clusterId) {
        setIsResolving(true)
        setErrorText(null)
        try {
            const { error } = await supabase.functions.invoke('resolve-incident', {
                body: { cluster_id: clusterId, official_id: userId },
            })
            if (error) throw error
            setSelectedIncident(null)
            await loadIncidents()
        } catch (err) {
            setErrorText(err.message)
        } finally {
            setIsResolving(false)
        }
    }

    async function handleSignOut() {
        await supabase.auth.signOut()
        window.location.reload()
    }

    const filteredIncidents = incidents.filter((incident) => {
        const matchesSearch =
            incident.emergency_type.toLowerCase().includes(searchQuery.toLowerCase()) ||
            incident.severity.toLowerCase().includes(searchQuery.toLowerCase())
        const tier = severityLevel(incident.severity).tier
        const matchesFilter = severityFilter === 'all' || tier === severityFilter
        return matchesSearch && matchesFilter
    })

    return (
        <div style={styles.appWrapper}>
            {/* --- Top nav --- */}
            <div style={styles.topNav}>
                <div style={styles.topNavLeft}>
                    <span style={styles.logo}>🛡 Ermergensee</span>
                    <button
                        style={{ ...styles.navTab, ...(activeTab === 'incidents' ? styles.navTabActive : {}) }}
                        onClick={() => setActiveTab('incidents')}
                    >
                        Active Operations
                    </button>
                    <button
                        style={{ ...styles.navTab, ...(activeTab === 'sos' ? styles.navTabActive : {}) }}
                        onClick={() => setActiveTab('sos')}
                    >
                        SOS Alerts
                    </button>
                    <button
                        style={{ ...styles.navTab, ...(activeTab === 'history' ? styles.navTabActive : {}) }}
                        onClick={() => setActiveTab('history')}
                    >
                        History
                    </button>
                    <span style={styles.navTabDisabled} title="Not built yet">Resources</span>
                    <span style={styles.navTabDisabled} title="Not built yet">Analytics</span>
                </div>
                <div style={styles.topNavRight}>
                    <span style={styles.agencyName}>{agencyName || 'Official'}</span>
                    <button onClick={handleSignOut} style={styles.signOutButton}>Sign Out</button>
                </div>
            </div>

            {activeTab === 'sos' ? (
                <SosMonitor />
            ) : activeTab === 'history' ? (
                <IncidentHistory userId={userId} />
            ) : (
                <div style={styles.body}>
                    {/* --- Sidebar --- */}
                    <div style={styles.sidebar}>
                        <div style={styles.sidebarHeader}>
                            <h3 style={styles.sidebarTitle}>Active Incidents</h3>
                            <span style={styles.liveBadge}>{incidents.length} Live</span>
                        </div>

                        <input
                            type="text"
                            placeholder="Search incidents..."
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            style={styles.searchInput}
                        />

                        <div style={styles.filterRow}>
                            {['critical', 'warning', 'all'].map((tier) => (
                                <button
                                    key={tier}
                                    onClick={() => setSeverityFilter(tier)}
                                    style={{
                                        ...styles.filterButton,
                                        ...(severityFilter === tier ? styles.filterButtonActive : {}),
                                    }}
                                >
                                    {tier.charAt(0).toUpperCase() + tier.slice(1)}
                                </button>
                            ))}
                        </div>

                        {errorText && <p style={styles.error}>{errorText}</p>}

                        <div style={styles.incidentList}>
                            {filteredIncidents.map((incident) => {
                                const sev = severityLevel(incident.severity)
                                return (
                                    <div
                                        key={incident.id}
                                        onClick={() => setSelectedIncident(incident)}
                                        style={{
                                            ...styles.incidentCard,
                                            boxShadow:
                                                selectedIncident?.id === incident.id
                                                    ? `0 0 0 2px ${sev.color}`
                                                    : '0 1px 3px rgba(0,0,0,0.08)',
                                        }}
                                    >
                    <span style={{ ...styles.severityBadge, backgroundColor: sev.color }}>
                      {incident.emergency_type.toUpperCase()} · {sev.label}
                    </span>
                                        <p style={styles.cardTitle}>
                                            {incident.severity.charAt(0).toUpperCase() + incident.severity.slice(1)}{' '}
                                            {incident.emergency_type.charAt(0).toUpperCase() + incident.emergency_type.slice(1)}
                                        </p>
                                        <p style={styles.cardTime}>{timeAgo(incident.created_at)}</p>
                                        <p style={styles.cardSub}>{incident.report_count} report(s)</p>
                                    </div>
                                )
                            })}
                            {filteredIncidents.length === 0 && (
                                <p style={styles.emptyText}>No incidents match this filter.</p>
                            )}
                        </div>
                    </div>

                    {/* --- Map --- */}
                    <div style={styles.mapArea}>
                        <MapContainer center={ACCRA_CENTER} zoom={13} style={{ height: '100%', width: '100%' }}>
                            <TileLayer
                                attribution='&copy; OpenStreetMap contributors'
                                url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
                            />
                            <MapRecenter target={selectedIncident} />
                            {incidents.map((incident) => (
                                <Marker
                                    key={incident.id}
                                    position={[incident.latitude, incident.longitude]}
                                    eventHandlers={{ click: () => setSelectedIncident(incident) }}
                                />
                            ))}
                        </MapContainer>

                        {/* --- Selected incident side panel --- */}
                        {selectedIncident && (
                            <div style={styles.selectedPanel}>
                                <div style={styles.selectedPanelHeader}>
                                    <span style={styles.selectedPanelLabel}>SELECTED INCIDENT</span>
                                    <span onClick={() => setSelectedIncident(null)} style={styles.closeX}>✕</span>
                                </div>
                                <p style={styles.selectedTitle}>
                                    🔴 {selectedIncident.severity.charAt(0).toUpperCase() + selectedIncident.severity.slice(1)}{' '}
                                    {selectedIncident.emergency_type.charAt(0).toUpperCase() + selectedIncident.emergency_type.slice(1)}
                                </p>
                                <p style={styles.selectedSub}>
                                    {selectedIncident.latitude.toFixed(4)}, {selectedIncident.longitude.toFixed(4)}
                                </p>

                                <div style={styles.statRow}>
                                    <div>
                                        <p style={styles.statLabel}>STATUS</p>
                                        <p style={styles.statValueActive}>● Active</p>
                                    </div>
                                    <div>
                                        <p style={styles.statLabel}>REPORTS</p>
                                        {/* "Units on scene" from the mockup isn't tracked in the
                        backend yet — showing real report_count instead as
                        the closest honest equivalent for now. */}
                                        <p style={styles.statValue}>{selectedIncident.report_count}</p>
                                    </div>
                                </div>

                                {errorText && <p style={styles.error}>{errorText}</p>}

                                <button
                                    onClick={() => setShowReportModal(true)}
                                    style={styles.viewReportButton}
                                >
                                    View Full Report
                                </button>
                                <button
                                    onClick={() => handleResolve(selectedIncident.id)}
                                    disabled={isResolving}
                                    style={styles.resolveButton}
                                >
                                    {isResolving ? 'Resolving...' : 'Confirm / Close'}
                                </button>
                            </div>
                        )}

                        {showReportModal && selectedIncident && (
                            <IncidentReportModal
                                incident={selectedIncident}
                                onClose={() => setShowReportModal(false)}
                                onResolve={(clusterId) => {
                                    handleResolve(clusterId)
                                    setShowReportModal(false)
                                }}
                                isResolving={isResolving}
                            />
                        )}
                    </div>
                </div>
            )}
        </div>
    )
}

const styles = {
    appWrapper: { display: 'flex', flexDirection: 'column', height: '100vh', fontFamily: 'system-ui, sans-serif' },
    topNav: {
        display: 'flex',
        justifyContent: 'space-between',
        alignItems: 'center',
        padding: '10px 20px',
        backgroundColor: '#fff',
    },
    topNavLeft: { display: 'flex', alignItems: 'center', gap: '16px' },
    topNavRight: { display: 'flex', alignItems: 'center', gap: '12px' },
    logo: { fontWeight: 800, fontSize: '16px', color: '#212121' },
    navTab: {
        border: 'none',
        background: 'none',
        padding: '6px 12px',
        borderRadius: '6px',
        cursor: 'pointer',
        fontWeight: 600,
        color: '#616161',
    },
    navTabActive: { backgroundColor: '#212121', color: '#fff' },
    navTabDisabled: { padding: '6px 12px', color: '#BDBDBD', cursor: 'not-allowed' },
    agencyName: { fontWeight: 600, color: '#424242' },
    signOutButton: {
        padding: '6px 12px',
        borderRadius: '6px',
        border: 'none',
        backgroundColor: '#F5F5F5',
        cursor: 'pointer',
    },
    body: { display: 'flex', flex: 1, overflow: 'hidden' },
    sidebar: {
        width: '320px',
        padding: '16px',
        display: 'flex',
        flexDirection: 'column',
        backgroundColor: '#FAFAFA',
    },
    sidebarHeader: { display: 'flex', justifyContent: 'space-between', alignItems: 'center' },
    sidebarTitle: { margin: 0, color: '#212121' },
    liveBadge: {
        backgroundColor: '#E8F5E9',
        color: '#2E7D32',
        fontSize: '12px',
        fontWeight: 700,
        padding: '2px 8px',
        borderRadius: '10px',
    },
    searchInput: {
        marginTop: '12px',
        padding: '10px',
        borderRadius: '8px',
        border: 'none',
        boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
        fontSize: '13px',
    },
    filterRow: { display: 'flex', gap: '6px', marginTop: '10px' },
    filterButton: {
        flex: 1,
        padding: '6px',
        fontSize: '12px',
        borderRadius: '6px',
        border: 'none',
        backgroundColor: '#fff',
        cursor: 'pointer',
    },
    filterButtonActive: { backgroundColor: '#212121', color: '#fff', border: 'none' },
    incidentList: { marginTop: '14px', overflowY: 'auto', flex: 1 },
    incidentCard: {
        padding: '12px',
        marginBottom: '10px',
        borderRadius: '10px',
        backgroundColor: '#fff',
        cursor: 'pointer',
    },
    severityBadge: {
        display: 'inline-block',
        color: '#fff',
        fontSize: '10px',
        fontWeight: 700,
        padding: '3px 6px',
        borderRadius: '4px',
        marginBottom: '6px',
    },
    cardTitle: { margin: '4px 0 2px 0', fontWeight: 700, color: '#212121' },
    cardTime: { margin: 0, fontSize: '12px', color: '#9E9E9E' },
    cardSub: { margin: 0, fontSize: '12px', color: '#757575' },
    mapArea: { flex: 1, position: 'relative' },
    selectedPanel: {
        position: 'absolute',
        top: '16px',
        right: '16px',
        width: '300px',
        backgroundColor: '#fff',
        borderRadius: '12px',
        boxShadow: '0 4px 16px rgba(0,0,0,0.15)',
        padding: '16px',
        zIndex: 1000,
    },
    selectedPanelHeader: { display: 'flex', justifyContent: 'space-between', alignItems: 'center' },
    selectedPanelLabel: { fontSize: '11px', fontWeight: 700, color: '#9E9E9E' },
    closeX: { cursor: 'pointer', color: '#9E9E9E' },
    selectedTitle: { fontWeight: 700, fontSize: '16px', margin: '10px 0 2px 0', color: '#212121' },
    selectedSub: { margin: 0, fontSize: '12px', color: '#757575' },
    statRow: { display: 'flex', gap: '24px', marginTop: '14px' },
    statLabel: { fontSize: '10px', color: '#9E9E9E', margin: 0, fontWeight: 700 },
    statValue: { margin: '2px 0 0 0', fontWeight: 700, color: '#212121' },
    statValueActive: { margin: '2px 0 0 0', fontWeight: 700, color: '#2E7D32' },
    viewReportButton: {
        width: '100%',
        marginTop: '16px',
        padding: '10px',
        borderRadius: '8px',
        border: 'none',
        backgroundColor: '#212121',
        color: '#fff',
        fontWeight: 600,
        cursor: 'pointer',
    },
    resolveButton: {
        width: '100%',
        marginTop: '8px',
        padding: '10px',
        borderRadius: '8px',
        border: 'none',
        backgroundColor: '#D32F2F',
        color: '#fff',
        fontWeight: 600,
        cursor: 'pointer',
    },
    error: { color: '#D32F2F', fontSize: '13px' },
    emptyText: { color: '#9E9E9E', fontSize: '14px' },
}