import QtQuick
import QtQuick.Window
import ".."

// Widget de escritorio: estado en vivo (cámara/pantalla) y últimos archivos recibidos.
Window {
    id: w
    width: 300; height: 188
    title: "drsconnect-widget-activity"
    color: "transparent"
    flags: Qt.Window | Qt.FramelessWindowHint | Qt.WindowDoesNotAcceptFocus
    signal activated()

    Glass {
        width: w.width
        height: w.height
        r: Theme.rPanel

        Text {
            x: 20; y: 16
            text: "ACTIVIDAD"
            color: Theme.ink3
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsSection
            font.weight: Font.Medium
            font.letterSpacing: 1.2
        }

        Row {
            x: 20; y: 38
            spacing: Theme.s2
            Pill {
                text: "Cámara"
                tone: backend.state.cam ? Theme.red : Theme.ink3
                dot: backend.state.cam
            }
            Pill {
                text: "Pantalla"
                tone: backend.state.screen ? Theme.accent : Theme.ink3
                dot: backend.state.screen
            }
        }

        Rectangle {
            x: 20; y: 72
            width: parent.width - 40
            height: 1
            color: Theme.hair
        }

        Column {
            x: 20; y: 82
            width: parent.width - 40
            spacing: Theme.s2

            Repeater {
                model: Math.min(3, backend.files.length)
                delegate: Item {
                    width: parent.width
                    height: 24

                    Rectangle {
                        x: 0
                        anchors.verticalCenter: parent.verticalCenter
                        width: 22; height: 22; radius: 6
                        color: Theme.iconBg
                        Icon {
                            anchors.fill: parent
                            glyph: ""
                            font.pixelSize: 11
                            color: Theme.ink2
                        }
                    }
                    Text {
                        x: 30
                        anchors.verticalCenter: parent.verticalCenter
                        width: parent.width - 82
                        elide: Text.ElideMiddle
                        text: backend.files[index].name
                        color: Theme.ink
                        font.family: Theme.fontUi
                        font.pixelSize: Theme.fsSmall
                    }
                    Text {
                        anchors.right: parent.right
                        anchors.verticalCenter: parent.verticalCenter
                        text: backend.files[index].age
                        color: Theme.ink3
                        font.family: Theme.fontMono
                        font.pixelSize: Theme.fsMicro
                    }
                }
            }

            Text {
                visible: backend.files.length === 0
                text: "Sin archivos recientes"
                color: Theme.ink3
                font.family: Theme.fontUi
                font.pixelSize: Theme.fsSmall
            }
        }

        MouseArea {
            anchors.fill: parent
            cursorShape: Qt.PointingHandCursor
            onClicked: w.activated()
        }
    }
}
