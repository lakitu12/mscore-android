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
#pragma once

#include <qqmlintegration.h>

#include <QList>
#include <QObject>
#include <QString>
#include <QStringList>
#include <functional>

#include "async/asyncable.h"
#include "modularity/ioc.h"
#include "interactive/iinteractive.h"
#include "rcommand/icommanddispatcher.h"

namespace mu::appshell {
// Command entry point for the touch shell.
//
// The desktop menu bar builds its model from the whole command registry and
// pulls in resources that the tablet build does not ship; it crashed on
// startup. This object exposes the handful of commands the shell needs as
// plain strings, so the QML side can stay a simple button row.
class AndroidCommandBar : public QObject, public muse::Contextable, public muse::async::Asyncable
{
    Q_OBJECT

    QML_ELEMENT

    Q_PROPERTY(bool nativeShellMode READ nativeShellMode CONSTANT)
    Q_PROPERTY(qreal nativeBottomInset READ nativeBottomInset NOTIFY nativeBottomInsetChanged)
    Q_PROPERTY(qreal nativeTopInset READ nativeTopInset NOTIFY nativeTopInsetChanged)
    Q_PROPERTY(qreal nativeLeftInset READ nativeLeftInset NOTIFY nativeLeftInsetChanged)
    Q_PROPERTY(qreal nativeRightInset READ nativeRightInset NOTIFY nativeRightInsetChanged)

    muse::ContextInject<muse::rcommand::ICommandDispatcher> commandDispatcher = { this };
    muse::ContextInject<muse::IInteractive> interactive = { this };

public:
    explicit AndroidCommandBar(QObject* parent = nullptr);
    ~AndroidCommandBar() override;

    Q_INVOKABLE void dispatch(const QString& commandCode);

    //! NOTE Page navigation is normally done by the dock main toolbar (the page tabs).
    //! The touch shell has no tab bar, so it asks the interactive service to open a page.
    Q_INVOKABLE void openUri(const QString& uri);

    //! NOTE QML console.log goes to stdout, which Android drops. The touch shell
    //! logs through here so a click can be followed in logcat (tag MSMENU).
    Q_INVOKABLE void trace(const QString& text);

    //! NOTE The native Android shell starts the engine with the score canvas
    //! filling the window and draws its own bars over it. QML hides its own
    //! bars when nativeShellMode is set.
    //!
    //! The insets are one value shared by the whole shell, but every page
    //! instantiates its own AndroidCommandBar. Keep them in static storage and
    //! notify every instance: with per-instance pending values the first page
    //! consumed the pending value and the editor's instance stayed at zero.
    static AndroidCommandBar* instance();
    static void setNativeBottomInset(qreal insetDp);
    static void setNativeTopInset(qreal insetDp);
    static void setNativeLeftInset(qreal insetDp);
    static void setNativeRightInset(qreal insetDp);

    //! NOTE The native shell has no account UI of its own: the Kotlin front
    //! end drives the cloud service (sign in/out, score list, open a cloud
    //! score) through these entry points, and the engine pushes the account
    //! state back through EngineBridge's listener (onUserAuthorized /
    //! onCloudScores). Static like the insets: no QML instance is required.
    static void cloudSignIn();
    static void cloudSignOut();
    static void cloudRefreshAccount();
    static void cloudLoadScores();
    static void cloudOpenScore(int scoreId, const QString& displayName);
    static QString cloudUserName();

    bool nativeShellMode() const;
    qreal nativeBottomInset() const { return s_nativeBottomInset; }
    qreal nativeTopInset() const { return s_nativeTopInset; }
    qreal nativeLeftInset() const { return s_nativeLeftInset; }
    qreal nativeRightInset() const { return s_nativeRightInset; }

    //! Called from QML when the window title (the score name) changes.
    Q_INVOKABLE void notifyNativeTitle(const QString& title);
    Q_INVOKABLE void notifyNativeNoteInput(bool active);

    //! Called from the native ScoreActivity when another score is opened in
    //! the same Qt window (the engine stays alive between scores).
    void openScoreFromNative(const QString& path);
    void newScoreFromNative(const QStringList& instrumentIds);
    void saveScoreFromNative(const QString& fallbackPath);

    //! Called from the native ScoreActivity's menu: opens the palettes (0),
    //! properties (1) or layout (2) sheet, or closes whichever is open.
    void requestPanel(int tab);
    void requestPanelClose();
    //! Called from the native ScoreActivity before another score is loaded:
    //! the QML editor refits its zoom to the new score once the view has it.
    void requestViewRefit();

    //! Called from QML when the panel sheet opens or closes, so the native
    //! bottom bars can hide while the sheet covers that part of the window.
    Q_INVOKABLE void notifyNativePanelOpened(bool opened);

signals:
    void nativeBottomInsetChanged();
    void nativeTopInsetChanged();
    void nativeLeftInsetChanged();
    void nativeRightInsetChanged();
    void panelRequested(int tab);
    void panelCloseRequested();
    void viewRefitRequested();

private:
    void closeOrSaveCurrentProject(const std::function<void()>& next);

    static QList<AndroidCommandBar*> s_instances;
    static qreal s_nativeBottomInset;
    static qreal s_nativeTopInset;
    static qreal s_nativeLeftInset;
    static qreal s_nativeRightInset;
};
}
