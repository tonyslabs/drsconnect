import QtQuick
import QtQuick.Window
import QtQuick.Dialogs

Window {
    id: win
    width: 980; height: 640
    minimumWidth: 800; minimumHeight: 560
    visible: true
    title: "drsconnect"
    color: "transparent"
    flags: Qt.Window | Qt.FramelessWindowHint

    property int page: Number(Qt.application.arguments.indexOf("--page") > 0 ? Qt.application.arguments[Qt.application.arguments.indexOf("--page") + 1] : 0)
    property int sel: 0
    property string pairCode: ""
    property int pairLeft: 0
    readonly property var st: backend.state
    readonly property var devs: st.devices || []
    readonly property var dev: sel < devs.length ? devs[sel] : null
    readonly property bool up: !!dev && dev.online

    Connections {
        target: backend
        function onPairResult(code, secs) { win.pairCode = code; win.pairLeft = secs }
        function onToast(msg) { toast.show(msg) }
    }
    Timer {
        interval: 1000; repeat: true; running: win.pairLeft > 0
        onTriggered: { win.pairLeft -= 1; if (win.pairLeft <= 0) win.pairCode = "" }
    }

    Glass {
        width: win.width
        height: win.height
        r: Theme.rPanel

        // ================= barra lateral =================
        Item {
            id: side
            width: 232
            anchors { left: parent.left; top: parent.top; bottom: parent.bottom; margins: 1 }
            clip: true

            // Fondo con esquinas redondeadas solo a la izquierda
            Rectangle {
                anchors.fill: parent
                anchors.rightMargin: -Theme.rPanel
                radius: Theme.rPanel - 1
                color: Theme.sideBg
            }
            // Separador vertical de 1 px
            Rectangle {
                anchors.right: parent.right
                width: 1
                height: parent.height
                color: Theme.hair
            }
            MouseArea { anchors.fill: parent; z: -1; onPressed: win.startSystemMove() }

            // Cabecera de app
            Row {
                x: 22; y: 20; spacing: 8
                Rectangle {
                    width: 8; height: 8; radius: 4
                    anchors.verticalCenter: parent.verticalCenter
                    color: st.agent ? Theme.green : Theme.red
                }
                Text {
                    text: "drsconnect"
                    color: Theme.ink
                    font.family: Theme.fontUi
                    font.pixelSize: 15
                    font.weight: Font.DemiBold
                    anchors.verticalCenter: parent.verticalCenter
                }
            }

            // Sección dispositivos
            Text {
                x: 22; y: 60
                text: "DISPOSITIVOS"
                color: Theme.ink3
                font.family: Theme.fontUi
                font.pixelSize: Theme.fsSection
                font.weight: Font.Medium
                font.letterSpacing: 1.2
            }

            Column {
                x: 12; y: 82
                width: parent.width - 24
                spacing: Theme.s1

                Repeater {
                    model: win.devs
                    delegate: Rectangle {
                        width: parent.width
                        height: 52
                        radius: Theme.rControl
                        readonly property bool active: win.page === 0 && win.sel === index
                        color: active ? Theme.selBg : (dm.containsMouse ? Theme.cardHover : "transparent")
                        border.width: active ? 1 : 0
                        border.color: Theme.selBorder
                        Behavior on color { ColorAnimation { duration: Theme.dHover } }

                        // Caja fija 28x28 en x = 10 (misma rejilla que Actividad/Emparejar)
                        Rectangle {
                            x: 10
                            anchors.verticalCenter: parent.verticalCenter
                            width: 28; height: 28; radius: Theme.rIcon
                            color: active ? Theme.alpha(Theme.accent, 0.28) : Theme.iconBg
                            Icon {
                                anchors.fill: parent
                                glyph: ""
                                font.pixelSize: 15
                                color: active ? Theme.ink : Theme.ink2
                            }
                        }

                        Column {
                            x: 48
                            anchors.verticalCenter: parent.verticalCenter
                            width: parent.width - 58
                            spacing: 1
                            Text {
                                width: parent.width
                                text: modelData.model.title
                                color: Theme.ink
                                font.family: Theme.fontUi
                                font.pixelSize: Theme.fsBody
                                font.weight: active ? Font.DemiBold : Font.Medium
                                elide: Text.ElideRight
                            }
                            Text {
                                width: parent.width
                                text: modelData.online
                                      ? (modelData.battery >= 0 ? "En línea · " + modelData.battery + " %" : "En línea")
                                      : "Sin conexión"
                                color: active ? Theme.ink2 : Theme.ink3
                                font.family: Theme.fontUi
                                font.pixelSize: Theme.fsSection
                                elide: Text.ElideRight
                            }
                        }

                        MouseArea {
                            id: dm
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: { win.sel = index; win.page = 0 }
                        }
                    }
                }

                Text {
                    visible: win.devs.length === 0
                    x: 10
                    text: "Ninguno emparejado"
                    color: Theme.ink3
                    font.family: Theme.fontUi
                    font.pixelSize: Theme.fsSmall
                }
            }

            // Separador sobre navegación inferior
            Rectangle {
                x: 16
                anchors.right: parent.right
                anchors.rightMargin: 16
                anchors.bottom: navCol.top
                anchors.bottomMargin: 12
                height: 1
                color: Theme.hair
            }

            // Navegación inferior (misma rejilla exacta: caja 28x28 en x = 10, texto en x = 48)
            Column {
                id: navCol
                x: 12
                anchors.bottom: parent.bottom
                anchors.bottomMargin: 16
                width: parent.width - 24
                spacing: Theme.s1

                Repeater {
                    model: [{ g: "", t: "Actividad", p: 1 }, { g: "", t: "Emparejar", p: 2 }]
                    delegate: Rectangle {
                        width: parent.width
                        height: 40
                        radius: Theme.rControl
                        readonly property bool active: win.page === modelData.p
                        color: active ? Theme.selBg : (nm.containsMouse ? Theme.cardHover : "transparent")
                        border.width: active ? 1 : 0
                        border.color: Theme.selBorder
                        Behavior on color { ColorAnimation { duration: Theme.dHover } }

                        Rectangle {
                            x: 10
                            anchors.verticalCenter: parent.verticalCenter
                            width: 28; height: 28; radius: Theme.rIcon
                            color: active ? Theme.alpha(Theme.accent, 0.28) : Theme.iconBg
                            Icon {
                                anchors.fill: parent
                                glyph: modelData.g
                                font.pixelSize: 14
                                color: active ? Theme.ink : Theme.ink2
                            }
                        }

                        Text {
                            x: 48
                            anchors.verticalCenter: parent.verticalCenter
                            text: modelData.t
                            color: active ? Theme.ink : Theme.ink2
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsBody
                            font.weight: active ? Font.Medium : Font.Normal
                        }

                        MouseArea {
                            id: nm
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: win.page = modelData.p
                        }
                    }
                }
            }
        }

        // ================= barra superior =================
        Item {
            id: top
            height: 44
            anchors { left: side.right; right: parent.right; top: parent.top }
            MouseArea { anchors.fill: parent; onPressed: win.startSystemMove() }

            Row {
                anchors.right: parent.right
                anchors.rightMargin: 14
                anchors.verticalCenter: parent.verticalCenter
                spacing: Theme.s1

                Repeater {
                    model: [{ g: "", a: "min" }, { g: "", a: "close" }]
                    delegate: Rectangle {
                        width: 28; height: 28; radius: 14
                        color: m.pressed ? Theme.cardHot : (m.containsMouse ? Theme.cardHover : "transparent")
                        Behavior on color { ColorAnimation { duration: Theme.dHover } }
                        Icon {
                            anchors.fill: parent
                            glyph: modelData.g
                            font.pixelSize: 11
                            color: m.containsMouse ? Theme.ink : Theme.ink3
                        }
                        MouseArea {
                            id: m
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: modelData.a === "close" ? Qt.quit() : win.showMinimized()
                        }
                    }
                }
            }
        }

        // ================= contenido =================
        Item {
            id: body
            anchors {
                left: side.right; right: parent.right
                top: top.bottom; bottom: parent.bottom
                leftMargin: Theme.s6; rightMargin: Theme.s6; bottomMargin: Theme.s5
            }

            // ---------- Página 0: Dispositivo ----------
            Item {
                anchors.fill: parent
                visible: win.page === 0 && !!win.dev

                // Pieza de acento: móvil compacto (≤45% de altura útil, ~120-132 px de ancho)
                Column {
                    id: phoneCol
                    x: 0
                    y: 12
                    width: 152
                    spacing: Theme.s3

                    Phone {
                        id: phone
                        anchors.horizontalCenter: parent.horizontalCenter
                        ratio: win.dev ? win.dev.model.ratio : 2.17
                        implicitWidth: Math.min(132, Math.floor((body.height * 0.445) / ratio))
                        brand: win.dev ? win.dev.model.brand : "android"
                        title: win.dev ? win.dev.model.title.toUpperCase() : ""
                        battery: win.dev ? win.dev.battery : -1
                        online: win.up
                        live: st.cam || st.screen
                    }

                    Pill {
                        anchors.horizontalCenter: parent.horizontalCenter
                        text: (st.cam || st.screen) ? "En vivo" : (win.up ? "En línea" : "Sin conexión")
                        tone: (st.cam || st.screen) ? Theme.red : (win.up ? Theme.green : Theme.ink3)
                        dot: true
                    }
                }

                Flickable {
                    anchors {
                        left: phoneCol.right; leftMargin: Theme.s5
                        right: parent.right; top: parent.top; bottom: parent.bottom
                    }
                    contentHeight: col.implicitHeight
                    clip: true
                    boundsBehavior: Flickable.StopAtBounds

                    Column {
                        id: col
                        width: parent.width
                        spacing: Theme.s2

                        Column {
                            spacing: 2
                            Text {
                                text: win.dev ? win.dev.model.title : ""
                                color: Theme.ink
                                font.family: Theme.fontUi
                                font.pixelSize: Theme.fsTitle
                                font.weight: Font.DemiBold
                            }
                            Text {
                                text: win.dev ? win.dev.name : ""
                                color: Theme.ink3
                                font.family: Theme.fontMono
                                font.pixelSize: Theme.fsSmall
                            }
                        }

                        Item { width: 1; height: Theme.s2 }

                        Text {
                            text: "CONEXIÓN"
                            color: Theme.ink3
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsSection
                            font.weight: Font.Medium
                            font.letterSpacing: 1.2
                            leftPadding: Theme.s1
                        }
                        Rectangle {
                            width: col.width
                            height: g1.implicitHeight
                            radius: Theme.rCard
                            color: Theme.card
                            border.width: 1
                            border.color: Theme.hair
                            clip: true

                            Column {
                                id: g1
                                width: parent.width
                                Row2 {
                                    width: parent.width
                                    glyph: ""
                                    title: "Estado"
                                    value: win.up ? "En línea" : "Sin conexión"
                                    dotColor: win.up ? Theme.green : Theme.red
                                }
                                Row2 {
                                    width: parent.width
                                    glyph: ""
                                    title: "Ruta"
                                    value: win.dev ? win.dev.route : ""
                                    monoValue: true
                                }
                                Row2 {
                                    width: parent.width
                                    glyph: ""
                                    title: "Batería"
                                    value: win.dev && win.dev.battery >= 0 ? win.dev.battery + " %" : "--"
                                    dotColor: win.dev && win.dev.battery >= 0 ? Theme.battColor(win.dev.battery) : "transparent"
                                    last: true
                                }
                            }
                        }

                        Item { width: 1; height: Theme.s2 }

                        Text {
                            text: "ACCIONES"
                            color: Theme.ink3
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsSection
                            font.weight: Font.Medium
                            font.letterSpacing: 1.2
                            leftPadding: Theme.s1
                        }
                        Row {
                            id: toggles
                            width: col.width
                            spacing: Theme.s2
                            readonly property real tw: (width - 2 * spacing) / 3
                            Tile { width: toggles.tw; height: 96; enabled: win.up; opacity: win.up ? 1 : 0.4
                                glyph: ""; title: "Cámara web"; sub: st.cam ? "en vivo" : "apagada"
                                on: st.cam; alert: true; onClicked: backend.setCamera(!st.cam) }
                            Tile { width: toggles.tw; height: 96; enabled: win.up; opacity: win.up ? 1 : 0.4
                                glyph: "\uf108"; title: "Espejo"; sub: st.screen ? "abierto" : "cerrado"
                                on: st.screen; onClicked: backend.setScreen(!st.screen) }
                            Tile { width: toggles.tw; height: 96; enabled: win.up; opacity: win.up ? 1 : 0.4
                                glyph: ""; title: "Sonar"; sub: st.ring ? "sonando" : "en silencio"
                                on: st.ring; alert: true; onClicked: backend.ring(!st.ring) }
                        }
                        Rectangle {
                            id: facingSel
                            width: col.width; height: 38; radius: Theme.rControl + 2
                            color: Theme.card; border.width: 1; border.color: Theme.hair
                            enabled: win.up; opacity: win.up ? 1 : 0.4
                            readonly property string cur: st.facing || "back"
                            Text { x: 14; anchors.verticalCenter: parent.verticalCenter; text: "Cámara a usar"
                                color: Theme.ink2; font.family: Theme.fontUi; font.pixelSize: Theme.fsBody }
                            Rectangle {
                                id: segBox
                                anchors.right: parent.right; anchors.rightMargin: 4; anchors.verticalCenter: parent.verticalCenter
                                width: 190; height: 30; radius: Theme.rControl; color: Qt.rgba(0, 0, 0, 0.28)
                                Rectangle {
                                    y: 2; height: parent.height - 4; width: segBox.width / 2 - 2; radius: Theme.rControl - 2
                                    x: facingSel.cur === "front" ? segBox.width / 2 : 2
                                    color: Theme.selBg; border.width: 1; border.color: Theme.selBorder
                                    Behavior on x { NumberAnimation { duration: 140; easing.type: Easing.OutCubic } }
                                }
                                Repeater {
                                    model: [{ k: "back", t: "Trasera" }, { k: "front", t: "Frontal" }]
                                    delegate: Item {
                                        x: index * segBox.width / 2; width: segBox.width / 2; height: segBox.height
                                        Text { anchors.centerIn: parent; text: modelData.t; font.family: Theme.fontUi; font.pixelSize: Theme.fsSmall
                                            font.weight: facingSel.cur === modelData.k ? Font.DemiBold : Font.Normal
                                            color: facingSel.cur === modelData.k ? Theme.ink : Theme.ink2 }
                                        MouseArea { anchors.fill: parent; enabled: !backend.switching && facingSel.cur !== modelData.k
                                            cursorShape: Qt.PointingHandCursor; onClicked: backend.setFacing(modelData.k) }
                                    }
                                }
                            }
                        }
                        Tile { width: col.width; height: 48; enabled: win.up; opacity: win.up ? 1 : 0.4
                            glyph: ""; title: "Enviar archivo al móvil"; onClicked: picker.open() }
                        Tile { width: col.width; height: 48; enabled: win.up; opacity: win.up ? 1 : 0.4
                            glyph: ""; title: "Archivos del móvil"; onClicked: backend.openPhoneFiles() }
                    }
                }
            }

            // Estado vacío sin dispositivos
            Column {
                visible: win.page === 0 && !win.dev
                anchors.centerIn: parent
                spacing: Theme.s2

                Rectangle {
                    width: 56; height: 56; radius: 16
                    color: Theme.card
                    border.width: 1; border.color: Theme.hair
                    anchors.horizontalCenter: parent.horizontalCenter
                    Icon { anchors.fill: parent; glyph: ""; font.pixelSize: 26; color: Theme.ink3 }
                }
                Item { width: 1; height: 4 }
                Text {
                    text: "Sin teléfonos emparejados"
                    color: Theme.ink
                    font.family: Theme.fontUi
                    font.pixelSize: Theme.fsHeading
                    font.weight: Font.DemiBold
                    anchors.horizontalCenter: parent.horizontalCenter
                }
                Text {
                    text: "Genera un código en Emparejar para conectar un dispositivo"
                    color: Theme.ink3
                    font.family: Theme.fontUi
                    font.pixelSize: Theme.fsBody
                    anchors.horizontalCenter: parent.horizontalCenter
                }
            }

            // ---------- Página 1: Actividad ----------
            Item {
                anchors.fill: parent
                visible: win.page === 1

                Column {
                    width: parent.width
                    spacing: Theme.s2

                    Text {
                        text: "Actividad"
                        color: Theme.ink
                        font.family: Theme.fontUi
                        font.pixelSize: Theme.fsTitle
                        font.weight: Font.DemiBold
                    }

                    Item { width: 1; height: Theme.s2 }

                    Text {
                        text: "RECIBIDOS"
                        color: Theme.ink3
                        font.family: Theme.fontUi
                        font.pixelSize: Theme.fsSection
                        font.weight: Font.Medium
                        font.letterSpacing: 1.2
                        leftPadding: Theme.s1
                    }

                    Rectangle {
                        visible: backend.files.length > 0
                        width: parent.width
                        height: fl.implicitHeight
                        radius: Theme.rCard
                        color: Theme.card
                        border.width: 1
                        border.color: Theme.hair
                        clip: true

                        Column {
                            id: fl
                            width: parent.width
                            Repeater {
                                model: backend.files
                                delegate: Row2 {
                                    width: fl.width
                                    glyph: ""
                                    title: modelData.name
                                    value: modelData.age
                                    monoValue: true
                                    chevron: true
                                    last: index === backend.files.length - 1
                                    onClicked: backend.openPath(modelData.path)
                                }
                            }
                        }
                    }

                    Rectangle {
                        visible: backend.files.length === 0
                        width: parent.width
                        height: 52
                        radius: Theme.rCard
                        color: Theme.card
                        border.width: 1
                        border.color: Theme.hair
                        Text {
                            x: Theme.s4
                            anchors.verticalCenter: parent.verticalCenter
                            text: "Aún no has recibido archivos"
                            color: Theme.ink3
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsBody
                        }
                    }

                    Item { width: 1; height: Theme.s2 }

                    Text {
                        text: "ALMACENAMIENTO"
                        color: Theme.ink3
                        font.family: Theme.fontUi
                        font.pixelSize: Theme.fsSection
                        font.weight: Font.Medium
                        font.letterSpacing: 1.2
                        leftPadding: Theme.s1
                    }

                    Rectangle {
                        width: parent.width
                        height: 44
                        radius: Theme.rCard
                        color: Theme.card
                        border.width: 1
                        border.color: Theme.hair
                        clip: true
                        Row2 {
                            anchors.fill: parent
                            glyph: ""
                            title: "Abrir carpeta de descargas"
                            chevron: true
                            last: true
                            onClicked: backend.openDownloads()
                        }
                    }
                }
            }

            // ---------- Página 2: Emparejar ----------
            Item {
                anchors.fill: parent
                visible: win.page === 2

                Column {
                    anchors.centerIn: parent
                    spacing: Theme.s4

                    Column {
                        anchors.horizontalCenter: parent.horizontalCenter
                        spacing: 6
                        Text {
                            text: "Emparejar un teléfono"
                            color: Theme.ink
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsTitle
                            font.weight: Font.DemiBold
                            anchors.horizontalCenter: parent.horizontalCenter
                        }
                        Text {
                            text: win.pairLeft > 0
                                  ? "Caduca en " + Math.floor(win.pairLeft / 60) + ":" + ("0" + win.pairLeft % 60).slice(-2)
                                  : "Introduce este código en la app móvil de drsconnect"
                            color: Theme.ink2
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsBody
                            anchors.horizontalCenter: parent.horizontalCenter
                        }
                    }

                    // Tarjeta para el código efímero en Doto
                    Rectangle {
                        width: 340
                        height: 112
                        radius: 16
                        color: Theme.card
                        border.width: 1
                        border.color: Theme.hair
                        anchors.horizontalCenter: parent.horizontalCenter

                        Text {
                            anchors.centerIn: parent
                            text: win.pairCode ? win.pairCode.replace(/(\d{3})(\d+)/, "$1 $2") : "··· ···"
                            color: win.pairCode ? Theme.ink : Theme.ink3
                            font.family: Theme.fontDot
                            font.pixelSize: 54
                            font.weight: Font.Bold
                        }
                    }

                    Rectangle {
                        width: 196
                        height: 40
                        radius: Theme.rControl
                        color: pm.pressed ? Theme.alpha(Theme.accent, 0.78)
                             : (pm.containsMouse ? "#1E8FFF" : Theme.accent)
                        anchors.horizontalCenter: parent.horizontalCenter
                        Behavior on color { ColorAnimation { duration: Theme.dHover } }

                        Text {
                            anchors.centerIn: parent
                            text: win.pairCode ? "Nuevo código" : "Generar código"
                            color: "#FFFFFF"
                            font.family: Theme.fontUi
                            font.pixelSize: Theme.fsBody
                            font.weight: Font.DemiBold
                        }
                        MouseArea {
                            id: pm
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: backend.pair()
                        }
                    }
                }
            }
        }

        // Toast discreto
        Rectangle {
            id: toast
            property string msg: ""
            function show(m) { msg = m; opacity = 1; hide.restart() }
            opacity: 0
            visible: opacity > 0.01
            anchors.horizontalCenter: parent.horizontalCenter
            anchors.bottom: parent.bottom
            anchors.bottomMargin: Theme.s5
            width: tt.implicitWidth + 32
            height: 34
            radius: 17
            color: Theme.ink
            Behavior on opacity { NumberAnimation { duration: Theme.dFade } }
            Text {
                id: tt
                anchors.centerIn: parent
                text: toast.msg
                color: "#0A0A0C"
                font.family: Theme.fontUi
                font.pixelSize: Theme.fsSmall
                font.weight: Font.Medium
            }
            Timer { id: hide; interval: 2600; onTriggered: toast.opacity = 0 }
        }
    }

    FileDialog { id: picker; title: "Enviar al móvil"; onAccepted: backend.sendFile(selectedFile.toString()) }
}
