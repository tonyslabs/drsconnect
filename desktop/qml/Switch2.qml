import QtQuick

// Interruptor estilo iOS/macOS fino y bien proporcionado.
Rectangle {
    id: root
    property bool checked: false
    property color tone: Theme.accent
    width: 38
    height: 22
    radius: 11
    color: checked ? tone : Theme.track
    border.width: checked ? 0 : 1
    border.color: Theme.hair

    Behavior on color { ColorAnimation { duration: 120 } }

    Rectangle {
        y: 2
        x: root.checked ? root.width - width - 2 : 2
        width: 18
        height: 18
        radius: 9
        color: "#FFFFFF"
        Behavior on x { NumberAnimation { duration: 140; easing.type: Easing.OutCubic } }
    }
}
