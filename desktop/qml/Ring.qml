import QtQuick
import QtQuick.Shapes

// Anillo de batería con el número en Doto (solo números efímeros, ≥24 px).
Item {
    id: root
    property real value: 0          // 0..100, <0 = sin dato
    property int thick: 8
    property color tone: Theme.battColor(value)
    implicitWidth: 120; implicitHeight: 120
    Shape {
        anchors.fill: parent
        layer.enabled: false
        preferredRendererType: Shape.CurveRenderer
        ShapePath {
            strokeColor: Theme.hair; strokeWidth: root.thick; fillColor: "transparent"; capStyle: ShapePath.RoundCap
            PathAngleArc { centerX: root.width / 2; centerY: root.height / 2
                radiusX: root.width / 2 - root.thick; radiusY: root.height / 2 - root.thick; startAngle: -90; sweepAngle: 360 }
        }
        ShapePath {
            strokeColor: root.tone; strokeWidth: root.thick; fillColor: "transparent"; capStyle: ShapePath.RoundCap
            PathAngleArc { centerX: root.width / 2; centerY: root.height / 2
                radiusX: root.width / 2 - root.thick; radiusY: root.height / 2 - root.thick; startAngle: -90
                sweepAngle: root.value < 0 ? 0 : Math.max(2, 360 * root.value / 100) }
        }
    }
    Text {
        anchors.centerIn: parent
        text: root.value < 0 ? "--" : Math.round(root.value)
        color: Theme.ink
        font.family: Theme.fontDot; font.pixelSize: root.width * 0.34; font.weight: Font.Bold
    }
}
