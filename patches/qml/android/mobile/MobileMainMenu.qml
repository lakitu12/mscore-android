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
import QtQuick.Controls

import Muse.Ui
import Muse.UiComponents

import MuseScore.AppShell

// Overflow menu of the touch editor. Replaces the desktop menu bar and the
// dock panel tabs with one flat, scrollable list.
//
// On a landscape phone the available height under the header is about 300dp,
// which is less than the list of entries, so the list must scroll; a popup
// sized to its content would push the panel entries off screen.
Popup {
    id: root

    // Tab index inside the panel sheet (0 palettes, 1 properties, 2 layout)
    signal sheetRequested(int tab)

    //! NOTE The desktop Add menu has eight submenus. A phone menu scrolls, and
    //! nested menus are slow to hit with a finger, so everything the desktop
    //! hides in Add lands on one second page instead. Intervals are the one
    //! group that does not fit there: nineteen entries would bury the rest, so
    //! they keep a page of their own, one step further down.
    property string page: "main"

    readonly property int rowHeight: 44
    readonly property int separatorHeight: 10

    //! NOTE Upstream menu titles carry desktop mnemonics ("&Add" becomes
    //! "添加 (&A)"). A touch list has nothing to underline, so the mnemonic
    //! tail is dropped instead of shown.
    function withoutMnemonic(text) {
        return text.replace(/\s*\(&[A-Za-z0-9]\)\s*$/, "")
    }

    width: Math.min(300, parent ? parent.width - 16 : 300)

    //! NOTE The Add page is a detour, not a place: closing the menu and
    //! opening it again should start from the top level.
    onOpened: root.page = "main"
    height: Math.min(menuColumn.implicitHeight + 2 * padding,
                    parent ? parent.height - y - 8 : 600)

    padding: 6

    closePolicy: Popup.CloseOnEscape | Popup.CloseOnPressOutside

    background: Rectangle {
        color: ui.theme.popupBackgroundColor
        radius: 12
        border.width: 1
        border.color: ui.theme.strokeColor
    }

    contentItem: Flickable {
        id: menuFlick

        contentWidth: width
        contentHeight: menuColumn.implicitHeight

        clip: true
        boundsBehavior: Flickable.StopAtBounds

        ScrollBar.vertical: ScrollBar {}

        Column {
            id: menuColumn

            width: menuFlick.width

            Repeater {
                model: root.page === "intervals" ? root.intervalEntries
                       : root.page === "add" ? root.addEntries : root.mainEntries

                delegate: Rectangle {
                    id: entryItem

                    required property var modelData

                    readonly property bool separator: Boolean(modelData) && modelData.label === ""

                    width: menuColumn.width
                    height: entryItem.separator ? root.separatorHeight : root.rowHeight

                    radius: 8

                    color: entryMouse.containsMouse && !entryItem.separator ? ui.theme.buttonColor : "transparent"

                    Text {
                        anchors.left: parent.left
                        anchors.leftMargin: 12
                        anchors.verticalCenter: parent.verticalCenter

                        visible: !entryItem.separator

                        text: entryItem.separator ? "" : entryItem.modelData.label

                        font: ui.theme.bodyFont
                        color: ui.theme.fontPrimaryColor
                    }

                    MouseArea {
                        id: entryMouse

                        anchors.fill: parent
                        hoverEnabled: true
                        enabled: !entryItem.separator

                        onClicked: {
                            var entry = entryItem.modelData

                            shell.trace("menu entry: " + entry.label
                                        + " | command: " + (entry.command || "")
                                        + " | page: " + (entry.gotoPage || ""))

                            if (entry.gotoPage) {
                                root.page = entry.gotoPage
                                menuFlick.contentY = 0
                                return
                            }

                            root.close()

                            if (entry.command) {
                                shell.dispatch(entry.command)
                            } else if (entry.sheetTab !== undefined) {
                                root.sheetRequested(entry.sheetTab)
                            }
                        }
                    }
                }
            }
        }
    }

    property var mainEntries: [
        { label: qsTrc("action", "Open"), command: "command://project/open" },
        { label: qsTrc("action", "New"), command: "command://project/new" },
        { label: qsTrc("action", "Save"), command: "command://project/save" },
        { label: qsTrc("action", "Save as"), command: "command://project/save-as" },
        { label: qsTrc("action", "Export"), command: "command://project/export" },
        { label: qsTrc("appshell", "Publish"), command: "command://project/publish" },
        { label: "", command: "" },
        { label: qsTrc("appshell", "Palettes"), command: "", sheetTab: 0 },
        { label: qsTrc("appshell", "Properties"), command: "", sheetTab: 1 },
        { label: qsTrc("appshell", "Layout"), command: "", sheetTab: 2 },
        { label: root.withoutMnemonic(qsTrc("appshell/menu/add", "&Add")) + "…", command: "", gotoPage: "add" },
        { label: "", command: "" },
        { label: qsTrc("notation", "Zoom in"), command: "command://notation/view/zoom-in" },
        { label: qsTrc("notation", "Zoom out"), command: "command://notation/view/zoom-out" },
        { label: qsTrc("notation", "Whole page"), command: "command://notation/view/zoom-to-whole-page" },
        { label: "", command: "" },
        { label: qsTrc("action", "Preferences"), command: "command://app/preferences" }
    ]

    // Everything the desktop keeps under Add, minus what the touch shell
    // already has on screen: note names are the pad, durations are the pad's
    // second row, tuplets and intervals start from the palette or selection.
    property var addEntries: [
        { label: "\u2190 " + qsTrc("global", "Back"), command: "", gotoPage: "main" },
        { label: "", command: "" },
        { label: qsTrc("inspector", "Text frame"), command: "command://notation/insert-textframe" },
        { label: qsTrc("inspector", "Horizontal frame"), command: "command://notation/insert-hbox" },
        { label: qsTrc("inspector", "Vertical frame"), command: "command://notation/insert-vbox" },
        { label: "", command: "" },
        { label: qsTrc("action", "Insert one measure before selection"), command: "command://notation/insert-measure" },
        { label: qsTrc("action", "Insert one measure at end of score"), command: "command://notation/append-measure" },
        { label: "", command: "" },
        { label: qsTrc("notation", "Lyrics"), command: "command://notation/add-lyrics" },
        { label: qsTrc("engraving", "Triplet"), command: "command://notation/add-tuplet/triplet" },
        //! NOTE The Add menu titles live in the appshell context and carry
        //! desktop mnemonics ("&Intervals"); the undoable action name is the
        //! same words without one, and it is already translated everywhere.
        { label: qsTrc("undoableAction", "Add interval"), command: "", gotoPage: "intervals" },
        { label: "", command: "" },
        // Lines. The desktop keeps ties and slurs apart (a tie sits on the note
        // input bar, a slur under Add > Lines); on a phone the finger cannot
        // tell them apart either, so both are named here.
        { label: qsTrc("action", "Tie"), command: "command://notation/toggle-tie" },
        { label: qsTrc("action", "Slur"), command: "command://notation/add-slur" },
        { label: qsTrc("action", "Laissez vibrer"), command: "command://notation/toggle-laissez-vibrer" },
        { label: root.withoutMnemonic(qsTrc("action", "&Note-anchored line")), command: "command://notation/add-noteline" },
        { label: qsTrc("inspector", "Crescendo"), command: "command://notation/add-hairpin/crescendo" },
        { label: qsTrc("inspector", "Diminuendo"), command: "command://notation/add-hairpin/diminuendo" },
        { label: "8va", command: "command://notation/add-ottava/8va" },
        { label: "8vb", command: "command://notation/add-ottava/8vb" }
    ]

    // Intervals, one page further down. The labels are the command
    // descriptions rather than the titles: the titles carry desktop mnemonics
    // ("Se&cond above") that read as noise on a touch list.
    property var intervalEntries: [
        { label: "\u2190 " + qsTrc("global", "Back"), command: "", gotoPage: "add" },
        { label: "", command: "" },
        { label: qsTrc("action", "Enter interval: unison"), command: "command://notation/add-interval/1" },
        { label: qsTrc("action", "Enter interval: second above"), command: "command://notation/add-interval/2" },
        { label: qsTrc("action", "Enter interval: third above"), command: "command://notation/add-interval/3" },
        { label: qsTrc("action", "Enter interval: fourth above"), command: "command://notation/add-interval/4" },
        { label: qsTrc("action", "Enter interval: fifth above"), command: "command://notation/add-interval/5" },
        { label: qsTrc("action", "Enter interval: sixth above"), command: "command://notation/add-interval/6" },
        { label: qsTrc("action", "Enter interval: seventh above"), command: "command://notation/add-interval/7" },
        { label: qsTrc("action", "Enter interval: octave above"), command: "command://notation/add-interval/8" },
        { label: qsTrc("action", "Enter interval: ninth above"), command: "command://notation/add-interval/9" },
        { label: qsTrc("action", "Enter interval: tenth above"), command: "command://notation/add-interval/10" },
        { label: "", command: "" },
        { label: qsTrc("action", "Enter interval: second below"), command: "command://notation/add-interval/-2" },
        { label: qsTrc("action", "Enter interval: third below"), command: "command://notation/add-interval/-3" },
        { label: qsTrc("action", "Enter interval: fourth below"), command: "command://notation/add-interval/-4" },
        { label: qsTrc("action", "Enter interval: fifth below"), command: "command://notation/add-interval/-5" },
        { label: qsTrc("action", "Enter interval: sixth below"), command: "command://notation/add-interval/-6" },
        { label: qsTrc("action", "Enter interval: seventh below"), command: "command://notation/add-interval/-7" },
        { label: qsTrc("action", "Enter interval: octave below"), command: "command://notation/add-interval/-8" },
        { label: qsTrc("action", "Enter interval: ninth below"), command: "command://notation/add-interval/-9" },
        { label: qsTrc("action", "Enter interval: tenth below"), command: "command://notation/add-interval/-10" }
    ]

    AndroidCommandBar {
        id: shell
    }
}