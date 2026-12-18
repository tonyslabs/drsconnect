import QtQuick

Item {
    id: root
    property string glyph: ""
    property real box: iconText.font.pixelSize + 4
    property alias font: iconText.font
    property alias color: iconText.color
    property alias horizontalAlignment: iconText.horizontalAlignment
    implicitWidth: box
    implicitHeight: box

    TextMetrics { id: metrics; font: iconText.font; text: root.glyph }
    Text {
        id: iconText
        text: root.glyph
        color: Theme.ink
        font.family: Theme.font
        font.pixelSize: 18
        renderType: Text.QtRendering
        x: root.width / 2 - metrics.tightBoundingRect.x - metrics.tightBoundingRect.width / 2
        y: root.height / 2 - baselineOffset - metrics.tightBoundingRect.y - metrics.tightBoundingRect.height / 2
    }
}
