import QtQuick

// Baldosa de acción sobria: icono en caja fija + título + subtítulo.
Rectangle {
    id: root
    property string glyph: ""
    property string title: ""
    property string sub: ""
    property bool on: false
    property bool alert: false
    signal clicked()

    implicitWidth: 150
    implicitHeight: 92
    radius: Theme.rCard
    color: on ? (alert ? Theme.alpha(Theme.red, 0.22) : Theme.selBg)
              : (ma.pressed ? Theme.cardHot : (ma.containsMouse ? Theme.cardHover : Theme.card))
    border.width: 1
    border.color: on ? (alert ? Theme.alpha(Theme.red, 0.40) : Theme.selBorder) : Theme.hair

    Behavior on color { ColorAnimation { duration: Theme.dHover } }

    readonly property bool compact: height < 60

    Row {
        visible: root.compact
        anchors.centerIn: parent
        spacing: Theme.s2
        Item {
            width: 24; height: 24; anchors.verticalCenter: parent.verticalCenter
            Icon {
                anchors.fill: parent
                glyph: root.glyph
                font.pixelSize: 14
                color: root.on ? (root.alert ? Theme.red : Theme.ink) : Theme.ink2
            }
        }
        Text {
            text: root.title
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsBody
            font.weight: Font.Medium
            color: Theme.ink
            anchors.verticalCenter: parent.verticalCenter
        }
    }

    Column {
        visible: !root.compact
        anchors.left: parent.left
        anchors.bottom: parent.bottom
        anchors.margins: Theme.s3
        spacing: 2

        Rectangle {
            width: 28; height: 28; radius: Theme.rIcon
            color: Theme.iconBg
            Icon {
                anchors.fill: parent
                glyph: root.glyph
                font.pixelSize: 15
                color: root.on ? (root.alert ? Theme.red : Theme.accent) : Theme.ink2
            }
        }
        Item { width: 1; height: 6 }
        Text {
            text: root.title
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsBody
            font.weight: Font.Medium
            color: Theme.ink
        }
        Text {
            text: root.sub
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsSection
            color: Theme.ink3
        }
    }

    MouseArea {
        id: ma
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        onClicked: root.clicked()
    }
}
