/*
 * SPDX-License-Identifier: GPL-3.0-only
 * MuseScore-Studio-CLA-applies
 *
 * MuseScore Studio
 * Music Composition & Notation
 *
 * Copyright (C) 2026 MuseScore Limited and others
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

pragma ComponentBehavior: Bound

import QtQuick
import QtQuick.Window

import Muse.Ui
import Muse.UiComponents

import MuseScore.AppShell
import MuseScore.NotationScene

// Touch layout of the notation editor.
//
//   header:  back / title / undo / redo / menu        (46dp)
//   score:   the usual NotationView, full width
//   bottom:  piano keyboard and note pad (only while note input is on), then
//            the transport bar
//   sheet:   palettes / properties / layout, on demand
//
// Nothing is permanently docked next to the score: on a 392dp tall landscape
// phone a 260dp side panel and three toolbar rows leave no room for music.
Item {
    id: root

    property NotationPageModel pageModel: null

    readonly property alias notationView: notationView
    readonly property alias paintView: notationView.paintView

    readonly property string scoreTitle: Window.window ? Window.window.title : ""

    // The note input bar model keeps the "note input" command item, whose check
    // state follows the notation engine. Binding to it mirrors the toolbar the
    // desktop shell shows without polling the engine.
    readonly property bool noteInputActive: root.noteInputItem ? root.noteInputItem.checked : false

    property var noteInputItem: null

    // Note input from the piano keyboard. Off by default: the pad with the note
    // names takes 88dp and the score keeps the rest of the screen.
    property bool pianoKeyboardVisible: false

    //! NOTE The zoom is fitted once the view has a matrix, and again whenever
    //! the window changes shape. A portrait window shows an A4 page at about
    //! half width, so it needs a page-width zoom; a landscape window is wider
    //! than the page already, so 100% is the honest default there. A rotation
    //! re-fits, which is what a reader expects from a page-shaped document.
    property bool zoomFitted: false
    property bool refitPending: false

    function fitZoom() {
        if (!root.paintView || root.width <= 0 || root.height <= 0) {
            return
        }

        if (root.height > root.width) {
            shell.dispatch("command://notation/view/zoom-to-page-width")
        } else {
            shell.dispatch("command://notation/view/zoom-to-100")
        }
    }

    function scheduleRefit() {
        if (!root.zoomFitted) {
            return
        }

        root.refitPending = true
        refitTimer.restart()
    }

    //! NOTE A rotation resizes the window in one frame while the
    //! NotationView's own layout follows in the next. Dispatching the fit
    //! from the same frame fits the page to the old viewport, which leaves
    //! a portrait page wider than the screen after turning from landscape.
    //! Wait a beat so the view has its new size when the fit is measured.
    Timer {
        id: refitTimer

        interval: 300
        repeat: false

        onTriggered: {
            root.refitPending = false
            root.fitZoom()
        }
    }

    onWidthChanged: root.scheduleRefit()
    onHeightChanged: root.scheduleRefit()

    function findNoteInputItem() {
        for (var i = 0; i < noteInputModel.length; ++i) {
            var row = noteInputModel.get(i)
            if (row && row.item && row.item.id.indexOf("command://notation/toggle-note-input") === 0) {
                return row.item
            }
        }

        return null
    }

    Component.onCompleted: {
        root.noteInputItem = root.findNoteInputItem()
        root.notifyNativeTitle()
        root.notifyNativeState()
    }

    onScoreTitleChanged: root.notifyNativeTitle()

    onNoteInputActiveChanged: root.notifyNativeState()

    function notifyNativeTitle() {
        if (shell.nativeShellMode) {
            shell.notifyNativeTitle(root.scoreTitle)
        }
    }

    function notifyNativeState() {
        if (shell.nativeShellMode) {
            shell.notifyNativeNoteInput(root.noteInputActive)
        }
    }

    // The desktop zoom is a percentage, which on a phone page shows a page
    // wider than the screen: a portrait A4 page needs about twice the width of
    // a portrait phone, and less than a landscape one. Fit the zoom once the
    // view has its first matrix, then keep it fitted across rotations.
    Connections {
        target: root.paintView

        function onMatrixChanged() {
            if (root.zoomFitted || !root.paintView) {
                return
            }

            root.zoomFitted = true
            Qt.callLater(root.fitZoom)
        }
    }

    // The upstream note input bar model: same commands, same check states as the
    // desktop toolbar, reused by the touch note pad.
    NoteInputBarModel {
        id: noteInputModel
    }

    Connections {
        target: noteInputModel

        function onItemsChanged() {
            root.noteInputItem = root.findNoteInputItem()
        }
    }

    Rectangle {
        anchors.fill: parent

        color: ui.theme.backgroundPrimaryColor
    }

    MobileTopBar {
        id: topBar

        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right

        //! NOTE The native Android shell draws its own top bar over this
        //! region; the bar keeps its height so the score view stays below it.
        visible: !shell.nativeShellMode

        title: root.scoreTitle

        onBackRequested: shell.openUri("musescore://home")
        onMenuRequested: {
            mainMenu.x = Math.max(8, root.width - mainMenu.width - 8)
            mainMenu.y = topBar.height + 4
            mainMenu.open()
        }
    }

    NotationView {
        id: notationView

        anchors.top: topBar.bottom
        anchors.topMargin: shell.nativeShellMode ? shell.nativeTopInset : 0
        anchors.left: parent.left
        anchors.leftMargin: shell.nativeShellMode ? shell.nativeLeftInset : 0
        anchors.right: parent.right
        anchors.rightMargin: shell.nativeShellMode ? shell.nativeRightInset : 0
        anchors.bottom: parent.bottom
        anchors.bottomMargin: shell.nativeShellMode ? shell.nativeBottomInset : bottomArea.height

        name: "MainNotationView"
        isMainView: true

        compactMode: true

        isNavigatorVisible: root.pageModel ? root.pageModel.isNavigatorVisible : false
        isBraillePanelVisible: root.pageModel ? root.pageModel.isBraillePanelVisible : false
    }

    // Android soft keyboards bind their IME to a real text item; the score is a
    // custom painted item and Qt never delivers inputMethodEvent to it, so
    // typing into score text (e.g. the number of a tempo mark) does nothing.
    // While a score text is edited, this hidden native TextInput takes focus
    // and forwards every committed chunk back into the score.
    TextInput {
        id: imeProxy

        x: 0
        y: topBar.height
        width: 1
        height: 1
        opacity: 0.01
        visible: true
        enabled: root.paintView && root.paintView.textEditing
        focus: false

        // Each change is exactly one committed batch; clear immediately so the
        // next keystroke starts from an empty buffer and is forwarded in full.
        onTextChanged: {
            if (text.length > 0 && root.paintView && root.paintView.textEditing) {
                root.paintView.commitImeText(text)
                text = ""
            }
        }

        // The proxy owns focus during editing, so editing keys that are not
        // IME commits (physical keyboard / adb keyevent) must go back to the
        // score, which owns the real text cursor.
        Keys.onPressed: function(event) {
            if (!root.paintView || !root.paintView.textEditing) {
                return
            }

            switch (event.key) {
            case Qt.Key_Backspace:
            case Qt.Key_Delete:
            case Qt.Key_Left:
            case Qt.Key_Right:
            case Qt.Key_Up:
            case Qt.Key_Down:
            case Qt.Key_Return:
            case Qt.Key_Enter:
                root.paintView.forwardImeKey(event.key, event.modifiers)
                event.accepted = true
                break
            }
        }
    }

    Connections {
        target: root.paintView

        function onTextEditingChanged(editing) {
            if (editing) {
                imeProxy.text = ""
                // Deferred so the view's own forceFocusIn() cannot take focus
                // back after the proxy has grabbed it.
                Qt.callLater(function() { imeProxy.forceActiveFocus() })
            } else {
                imeProxy.focus = false
                root.paintView.forceFocusIn()
            }
        }
    }

    Column {
        id: bottomArea

        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom

        visible: !shell.nativeShellMode

        MobilePianoKeyboard {
            width: parent.width

            visible: root.noteInputActive && root.pianoKeyboardVisible
        }

        MobileNotePad {
            width: parent.width

            model: noteInputModel
            visible: root.noteInputActive

            keyboardVisible: root.pianoKeyboardVisible

            onKeyboardToggleRequested: {
                root.pianoKeyboardVisible = !root.pianoKeyboardVisible
            }
        }

        MobileTransportBar {
            width: parent.width

            noteInputActive: root.noteInputActive
        }
    }

    MobilePanelSheet {
        id: panelSheet

        anchors.fill: parent
        anchors.leftMargin: shell.nativeShellMode ? shell.nativeLeftInset : 0
        anchors.rightMargin: shell.nativeShellMode ? shell.nativeRightInset : 0

        notationView: root.paintView
        bottomInset: shell.nativeShellMode ? Math.round(shell.nativeBottomInset) : 0
    }

    MobileMainMenu {
        id: mainMenu

        onSheetRequested: function(tab) {
            panelSheet.open(tab)
        }
    }

    AndroidCommandBar {
        id: shell
    }

    // The native ScoreActivity drives the panel sheet from its menu and the
    // back key, and hides its bottom bars while the sheet is open.
    Connections {
        target: shell

        function onPanelRequested(tab) {
            panelSheet.open(tab)
        }

        function onPanelCloseRequested() {
            panelSheet.close()
        }

        function onViewRefitRequested() {
            root.zoomFitted = false
        }
    }

    Connections {
        target: panelSheet

        function onOpenedChanged() {
            if (shell.nativeShellMode) {
                shell.notifyNativePanelOpened(panelSheet.opened)
            }
        }
    }
}
