import QtQuick

// Superficie de vidrio oscuro: relleno translúcido (picom desenfoca detrás),
// borde fino de 1 px y reflejo superior discreto. Compatible con backend software.
Rectangle {
    id: root
    property int r: Theme.rPanel
    property bool lit: false
    radius: r
    color: Theme.glass
    border.width: 1
    border.color: Theme.hair

    Rectangle {
        anchors.fill: parent
        anchors.margins: 1
        radius: Math.max(0, root.r - 1)
        gradient: Gradient {
            GradientStop { position: 0.0; color: Theme.glassHi }
            GradientStop { position: 0.28; color: "transparent" }
        }
    }
}
