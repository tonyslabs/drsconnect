import QtQuick

// Maqueta vectorial compacta del teléfono (pieza de acento, ancho ~120-140 px).
Item {
    id: root
    property real ratio: 2.17
    property string brand: "samsung"
    property string title: ""
    property int battery: -1
    property bool live: false
    property bool online: true
    property date now: new Date()

    implicitWidth: 124
    implicitHeight: Math.round(implicitWidth * ratio)
    width: implicitWidth
    height: implicitHeight

    readonly property real u: width / 124

    Timer { interval: 15000; running: true; repeat: true; onTriggered: root.now = new Date() }

    // Botones laterales proporcionales
    Rectangle {
        x: parent.width - 0.5
        y: Math.round(parent.height * 0.22)
        width: 2
        height: Math.round(28 * root.u)
        radius: 1
        color: "#3c3c44"
    }
    Rectangle {
        x: parent.width - 0.5
        y: Math.round(parent.height * 0.35)
        width: 2
        height: Math.round(16 * root.u)
        radius: 1
        color: "#3c3c44"
    }

    // Cuerpo del dispositivo
    Rectangle {
        id: body
        anchors.fill: parent
        radius: Math.round(width * 0.165)
        color: "#0e0e12"
        border.width: 1.5
        border.color: "#3e3e46"

        // Pantalla
        Rectangle {
            id: scr
            anchors.fill: parent
            anchors.margins: Math.max(3, Math.round(4 * root.u))
            radius: Math.max(4, body.radius - anchors.margins + 1)
            clip: true

            gradient: Gradient {
                GradientStop { position: 0.0;  color: root.online ? "#202b4a" : "#1a1a20" }
                GradientStop { position: 0.55; color: root.online ? "#131b31" : "#121216" }
                GradientStop { position: 1.0;  color: root.online ? "#0b0f1c" : "#0b0b0e" }
            }

            // Brillo sutil superior de vidrio
            Rectangle {
                anchors.fill: parent
                radius: scr.radius
                gradient: Gradient {
                    GradientStop { position: 0.0; color: Qt.rgba(1, 1, 1, 0.06) }
                    GradientStop { position: 0.35; color: "transparent" }
                }
            }

            // Cámara frontal: orificio (Android) o isla (Apple)
            Rectangle {
                visible: root.brand !== "apple"
                anchors.horizontalCenter: parent.horizontalCenter
                y: Math.round(6 * root.u)
                width: Math.max(5, Math.round(6 * root.u))
                height: width
                radius: width / 2
                color: "#050507"
            }
            Rectangle {
                visible: root.brand === "apple"
                anchors.horizontalCenter: parent.horizontalCenter
                y: Math.round(5 * root.u)
                width: Math.round(32 * root.u)
                height: Math.round(9 * root.u)
                radius: height / 2
                color: "#050507"
            }

            // Indicador discreto de cámara/pantalla en vivo + batería mínima
            Row {
                anchors.right: parent.right
                anchors.rightMargin: Math.round(12 * root.u)
                y: Math.round(7 * root.u)
                spacing: 4

                Rectangle {
                    visible: root.live
                    width: 5; height: 5; radius: 2.5
                    color: Theme.red
                    anchors.verticalCenter: parent.verticalCenter
                }
                Rectangle {
                    visible: root.battery >= 0
                    width: 13; height: 6; radius: 2
                    color: "transparent"
                    border.width: 1
                    border.color: Qt.rgba(1, 1, 1, 0.55)
                    anchors.verticalCenter: parent.verticalCenter

                    Rectangle {
                        x: 1.5; y: 1.5
                        height: 3; radius: 0.8
                        width: Math.max(1, Math.round(10 * Math.min(100, Math.max(0, root.battery)) / 100))
                        color: Theme.battColor(root.battery)
                    }
                }
            }

            // Reloj de bloqueo proporcional en Inter (sin Doto)
            Column {
                anchors.horizontalCenter: parent.horizontalCenter
                y: Math.round(scr.height * 0.19)
                spacing: 2

                Text {
                    anchors.horizontalCenter: parent.horizontalCenter
                    text: Qt.formatTime(root.now, "hh:mm")
                    color: root.online ? Theme.ink : Theme.ink2
                    font.family: Theme.fontUi
                    font.pixelSize: Math.max(18, Math.round(scr.width * 0.25))
                    font.weight: Font.Light
                    font.letterSpacing: -0.5
                }
                Text {
                    anchors.horizontalCenter: parent.horizontalCenter
                    text: Qt.locale("es_ES").toString(root.now, "ddd d MMM")
                    color: Qt.rgba(1, 1, 1, 0.58)
                    font.family: Theme.fontUi
                    font.pixelSize: Math.max(8, Math.round(scr.width * 0.082))
                    font.weight: Font.Normal
                }
            }

            // Nombre discreto del modelo y barra de gestos inferior
            Text {
                anchors.horizontalCenter: parent.horizontalCenter
                anchors.bottom: homeBar.top
                anchors.bottomMargin: Math.round(6 * root.u)
                text: root.title
                color: Qt.rgba(1, 1, 1, 0.34)
                font.family: Theme.fontMono
                font.pixelSize: Math.max(7, Math.round(7.5 * root.u))
                font.letterSpacing: 0.8
            }
            Rectangle {
                id: homeBar
                anchors.horizontalCenter: parent.horizontalCenter
                anchors.bottom: parent.bottom
                anchors.bottomMargin: Math.round(5 * root.u)
                width: Math.round(scr.width * 0.36)
                height: 2.5
                radius: 1.25
                color: Qt.rgba(1, 1, 1, 0.28)
            }
        }
    }

    // Reflejo exterior fino del marco
    Rectangle {
        anchors.fill: parent
        radius: body.radius
        color: "transparent"
        border.width: 1
        border.color: Qt.rgba(1, 1, 1, 0.09)
    }
}
