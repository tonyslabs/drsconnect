import QtQuick

// Fila de lista agrupada (macOS/iOS): caja de icono fija 28x28, título, valor/estado, interruptor o chevron.
Item {
    id: root
    property string glyph: ""
    property color tint: Theme.ink2
    property string title: ""
    property string value: ""
    property bool monoValue: false
    property color dotColor: "transparent"
    property bool toggle: false
    property bool checked: false
    property color toggleTone: Theme.accent
    property bool chevron: false
    property bool last: false
    property bool enabled2: true
    readonly property bool interactive: toggle || chevron
    signal clicked()

    height: 44
    opacity: enabled2 ? 1.0 : 0.42

    // Hover y pulsación sutiles solo en filas interactivas
    Rectangle {
        anchors.fill: parent
        color: !root.interactive ? "transparent"
             : (ma.pressed ? Theme.cardHot : (ma.containsMouse ? Theme.cardHover : "transparent"))
        Behavior on color { ColorAnimation { duration: Theme.dHover } }
    }

    // Caja fija 28x28 para el icono (rejilla uniforme)
    Rectangle {
        x: 12
        anchors.verticalCenter: parent.verticalCenter
        width: 28
        height: 28
        radius: Theme.rIcon
        color: Theme.iconBg

        Icon {
            anchors.fill: parent
            glyph: root.glyph
            font.pixelSize: 14
            color: root.tint
        }
    }

    // Título alineado en x = 52
    Text {
        x: 52
        anchors.verticalCenter: parent.verticalCenter
        width: Math.max(0, parent.width - 52 - (root.toggle ? 64 : root.chevron ? 120 : 120))
        text: root.title
        color: Theme.ink
        font.family: Theme.fontUi
        font.pixelSize: Theme.fsBody
        font.weight: Font.Normal
        elide: Text.ElideRight
    }

    // Valor + punto de estado opcional
    Row {
        visible: root.value !== ""
        anchors.right: parent.right
        anchors.rightMargin: root.chevron ? 36 : 16
        anchors.verticalCenter: parent.verticalCenter
        spacing: 6

        Rectangle {
            visible: root.dotColor.a > 0
            width: 7
            height: 7
            radius: 3.5
            color: root.dotColor
            anchors.verticalCenter: parent.verticalCenter
        }
        Text {
            text: root.value
            color: Theme.ink2
            font.family: root.monoValue ? Theme.fontMono : Theme.fontUi
            font.pixelSize: root.monoValue ? Theme.fsSmall : Theme.fsBody
            anchors.verticalCenter: parent.verticalCenter
        }
    }

    // Interruptor
    Switch2 {
        visible: root.toggle
        anchors.right: parent.right
        anchors.rightMargin: 14
        anchors.verticalCenter: parent.verticalCenter
        checked: root.checked
        tone: root.toggleTone
    }

    // Chevron en caja cuadrada fija, centrado con el texto
    Item {
        visible: root.chevron
        width: 20
        height: 20
        anchors.right: parent.right
        anchors.rightMargin: 12
        anchors.verticalCenter: parent.verticalCenter

        Icon {
            anchors.fill: parent
            glyph: ""
            font.pixelSize: 10
            color: Theme.ink3
        }
    }

    // Separador alineado al texto (x = 52)
    Rectangle {
        visible: !root.last
        x: 52
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        height: 1
        color: Theme.hair
    }

    MouseArea {
        id: ma
        anchors.fill: parent
        enabled: root.enabled2 && root.interactive
        hoverEnabled: true
        cursorShape: root.interactive ? Qt.PointingHandCursor : Qt.ArrowCursor
        onClicked: root.clicked()
    }
}
