import QtQuick
import QtQuick.Window
import ".."

// Widget de escritorio: estado del teléfono (anillo de batería + estado + ruta).
Window {
    id: w
    width: 300; height: 188
    title: "drsconnect-widget-phone"
    color: "transparent"
    flags: Qt.Window | Qt.FramelessWindowHint | Qt.WindowDoesNotAcceptFocus
    property var dev: (backend.state.devices && backend.state.devices.length) ? backend.state.devices[0] : null
    signal activated()

    Glass {
        width: w.width
        height: w.height
        r: Theme.rPanel

        Text {
            x: 20; y: 16
            text: "TELÉFONO"
            color: Theme.ink3
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsSection
            font.weight: Font.Medium
            font.letterSpacing: 1.2
        }

        Ring {
            id: ring
            x: 20; y: 48
            width: 108; height: 108
            value: w.dev ? w.dev.battery : -1
            thick: 6
        }

        Column {
            x: 146
            anchors.verticalCenter: ring.verticalCenter
            width: w.width - 166
            spacing: Theme.s2

            Column {
                width: parent.width
                spacing: 2
                Text {
                    width: parent.width
                    text: w.dev ? w.dev.model.title : "Sin móvil"
                    color: Theme.ink
                    font.family: Theme.fontUi
                    font.pixelSize: 15
                    font.weight: Font.DemiBold
                    elide: Text.ElideRight
                }
                Text {
                    width: parent.width
                    visible: !!w.dev
                    text: w.dev ? w.dev.name : ""
                    color: Theme.ink3
                    font.family: Theme.fontMono
                    font.pixelSize: Theme.fsMicro
                    elide: Text.ElideRight
                }
            }

            Pill {
                text: w.dev && w.dev.online ? "En línea" : "Sin conexión"
                tone: w.dev && w.dev.online ? Theme.green : Theme.red
            }

            Text {
                width: parent.width
                text: w.dev ? w.dev.route : ""
                color: Theme.ink2
                font.family: Theme.fontMono
                font.pixelSize: Theme.fsSection
                elide: Text.ElideRight
            }
        }

        MouseArea {
            anchors.fill: parent
            cursorShape: Qt.PointingHandCursor
            onClicked: w.activated()
        }
    }
}
