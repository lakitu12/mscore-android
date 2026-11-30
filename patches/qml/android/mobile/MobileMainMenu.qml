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
    //! hides in Add lands on one second page instead.
    property bool addPage: false

    readonly property int rowHeight: 44
    readonly property int separatorHeight: 10

    width: Math.min(300, parent ? parent.width - 16 : 300)

    //! NOTE The Add page is a detour, not a place: closing the menu and
    //! opening it again should start from the top level.
    onOpened: root.addPage = false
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
                model: root.addPage ? root.addEntries : root.mainEntries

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

                            if (entry.addPage) {
                                root.addPage = true
                                return
                            }

                            if (entry.backToMain) {
                                root.addPage = false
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
        { label: qsTrc("action", "Publish"), command: "command://project/publish" },
        { label: "", command: "" },
        { label: qsTrc("appshell", "Palettes"), command: "", sheetTab: 0 },
        { label: qsTrc("appshell", "Properties"), command: "", sheetTab: 1 },
        { label: qsTrc("appshell", "Layout"), command: "", sheetTab: 2 },
        { label: qsTrc("appshell", "Add…"), command: "", addPage: true },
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
        { label: "\u2190 " + qsTrc("global", "Back"), command: "", backToMain: true },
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
        { label: qsTrc("notation", "Slur"), command: "command://notation/add-slur" },
        { label: qsTrc("inspector", "Crescendo"), command: "command://notation/add-hairpin/crescendo" },
        { label: qsTrc("inspector", "Diminuendo"), command: "command://notation/add-hairpin/diminuendo" },
        { label: "8va", command: "command://notation/add-ottava/8va" },
        { label: "8vb", command: "command://notation/add-ottava/8vb" }
    ]

    AndroidCommandBar {
        id: shell
    }
}