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

    readonly property int rowHeight: 44
    readonly property int separatorHeight: 10

    width: Math.min(300, parent ? parent.width - 16 : 300)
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
                model: root.entries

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
                            root.close()

                            if (entryItem.modelData.command) {
                                shell.dispatch(entryItem.modelData.command)
                            } else if (entryItem.modelData.sheetTab !== undefined) {
                                root.sheetRequested(entryItem.modelData.sheetTab)
                            }
                        }
                    }
                }
            }
        }
    }

    property var entries: [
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
        { label: "", command: "" },
        { label: qsTrc("notation", "Zoom in"), command: "command://notation/view/zoom-in" },
        { label: qsTrc("notation", "Zoom out"), command: "command://notation/view/zoom-out" },
        { label: qsTrc("notation", "Whole page"), command: "command://notation/view/zoom-to-whole-page" },
        { label: "", command: "" },
        { label: qsTrc("action", "Preferences"), command: "command://app/preferences" }
    ]

    AndroidCommandBar {
        id: shell
    }
}