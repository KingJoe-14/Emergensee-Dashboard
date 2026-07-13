import { useState, useEffect } from 'react'
import { MapContainer, TileLayer, Marker, Popup, useMap } from 'react-leaflet'
import L from 'leaflet'
import { supabase } from '../supabaseClient'

const sosIcon = new L.Icon({
    iconUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon.png',
    iconRetinaUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon-2x.png',
    shadowUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-shadow.png',
    iconSize: [25, 41],
    iconAnchor: [12, 41],
})

const ACCRA_CENTER = [5.6037, -0.187]

function timeAgo(isoTimestamp) {
    const minutes = Math.floor((Date.now() - new Date(isoTimestamp).getTime()) / 60000)
    if (minutes < 1) return 'just now'
    if (minutes < 60) return `${minutes}min ago`
    return `${Math.floor(minutes / 60)}h ago`
}

function MapRecenter({ target }) {
    const map = useMap()
    useEffect(() => {
        if (target) map.setView([target.latitude, target.longitude], 15)
    }, [target, map])
    return null
}

export default function SosMonitor() {
    const [sosEvents, setSosEvents] = useState([])
    const [selected, setSelected] = useState(null)
    const [errorText, setErrorText] = useState(null)

    async function loadSosEvents() {
        const { data, error } = await supabase
            .from('sos_events_view')
            .select('*')
            .eq('status', 'active')
            .order('created_at', { ascending: false })

        if (error) {
            setErrorText(error.message)
        } else {
            setSosEvents(data)
        }
    }

    useEffect(() => {
        loadSosEvents()

        const channel = supabase
            .channel('sos_monitor_changes')
            .on('postgres_changes', { event: '*', schema: 'public', table: 'sos_events' }, () => loadSosEvents())
            .on('postgres_changes', { event: '*', schema: 'public', table: 'sos_location_updates' }, () => loadSosEvents())
            .subscribe()

        return () => {
            supabase.removeChannel(channel)
        }
    }, [])

    return (
        <div style={styles.body}>
            <div style={styles.listPanel}>
                <h3 style={styles.listTitle}>Active SOS Alerts ({sosEvents.length})</h3>
                {errorText && <p style={styles.error}>{errorText}</p>}
                {sosEvents.length === 0 && <p style={styles.emptyText}>No active SOS alerts right now.</p>}

                {sosEvents.map((sos) => (
                    <div
                        key={sos.id}
                        onClick={() => setSelected(sos)}
                        style={{
                            ...styles.listItem,
                            border: selected?.id === sos.id ? '2px solid #D32F2F' : '1px solid #FFCDD2',
                        }}
                    >
                        <div style={styles.listItemHeader}>
                            <span style={styles.sosBadge}>SOS ACTIVE</span>
                            <span style={styles.timeText}>started {timeAgo(sos.created_at)}</span>
                        </div>
                        <p style={styles.name}>{sos.full_name || 'Unknown user'}</p>
                        <p style={styles.subText}>Last ping: {timeAgo(sos.last_ping_at)}</p>
                    </div>
                ))}
            </div>

            <div style={styles.mapPanel}>
                <MapContainer center={ACCRA_CENTER} zoom={13} style={{ height: '100%', width: '100%' }}>
                    <TileLayer
                        attribution='&copy; OpenStreetMap contributors'
                        url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
                    />
                    <MapRecenter target={selected} />

                    {sosEvents.map((sos) => (
                        <Marker
                            key={sos.id}
                            position={[sos.latitude, sos.longitude]}
                            icon={sosIcon}
                            eventHandlers={{ click: () => setSelected(sos) }}
                        >
                            <Popup>
                                <strong>{sos.full_name || 'Unknown user'}</strong>
                                <br />
                                SOS started {timeAgo(sos.created_at)}
                                <br />
                                Last ping: {timeAgo(sos.last_ping_at)}
                            </Popup>
                        </Marker>
                    ))}
                </MapContainer>
            </div>
        </div>
    )
}

const styles = {
    body: { display: 'flex', flex: 1, overflow: 'hidden' },
    listPanel: {
        width: '360px',
        padding: '16px',
        overflowY: 'auto',
        backgroundColor: '#FFF8F8',
        borderRight: '1px solid #FFCDD2',
    },
    listTitle: { marginTop: 0, color: '#212121' },
    listItem: {
        padding: '12px',
        marginBottom: '10px',
        borderRadius: '10px',
        backgroundColor: '#fff',
        cursor: 'pointer',
    },
    listItemHeader: {
        display: 'flex',
        justifyContent: 'space-between',
        alignItems: 'center',
        marginBottom: '6px',
    },
    sosBadge: {
        color: '#fff',
        fontSize: '10px',
        fontWeight: 700,
        padding: '3px 6px',
        borderRadius: '4px',
        backgroundColor: '#D32F2F',
    },
    timeText: { fontSize: '12px', color: '#9E9E9E' },
    name: { margin: '4px 0 2px 0', fontWeight: 700, color: '#212121' },
    subText: { margin: 0, fontSize: '13px', color: '#757575' },
    mapPanel: { flex: 1 },
    error: { color: '#D32F2F', fontSize: '13px' },
    emptyText: { color: '#9E9E9E', fontSize: '14px' },
}