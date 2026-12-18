import QtQuick

Rectangle {
    id: root
    property string text: ""
    property color tone: Theme.ink2
    property bool dot: true
    implicitHeight: 22
    implicitWidth: row.implicitWidth + 18
    radius: Theme.rPill
    color: Theme.alpha(tone, 0.14)
    border.width: 1
    border.color: Theme.alpha(tone, 0.24)

    Row {
        id: row
        anchors.centerIn: parent
        spacing: 6

        Rectangle {
            visible: root.dot
            width: 6
            height: 6
            radius: 3
            color: root.tone
            anchors.verticalCenter: parent.verticalCenter
        }
        Text {
            text: root.text
            color: root.tone
            font.family: Theme.fontUi
            font.pixelSize: Theme.fsSection
            font.weight: Font.Medium
            anchors.verticalCenter: parent.verticalCenter
        }
    }
}
