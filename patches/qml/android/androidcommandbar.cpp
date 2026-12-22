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
#include "androidcommandbar.h"

#include "async/promise.h"
#include "cloud/musescorecom/imusescorecomservice.h"
#include "engraving/dom/accidental.h"
#include "engraving/types/types.h"
#include "interactive/iinteractive.h"
#include "interactive/iplatforminteractive.h"
#include "io/path.h"
#include "notation/iinstrumentsrepository.h"
#include "notation/types/instrumentstypes.h"
#include "notation/inotationcommandscontroller.h"
#include "notation/inotationconfiguration.h"
#include "notation/types/tempo.h"
#include "playback/iplaybackcontroller.h"
#include "project/icloseprojectscenario.h"
#include "project/inotationproject.h"
#include "project/iopenprojectscenario.h"
#include "project/iprojectcreator.h"
#include "project/iprojectsession.h"
#include "project/isaveprojectscenario.h"
#include "project/types/projectcreateoptions.h"
#include "project/types/projectfile.h"
#include "types/uri.h"
#include "ui/iuiconfiguration.h"

#include <android/log.h>
#include <QDateTime>
#include <QDir>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonObject>
#include <QJsonDocument>
#include <QMutex>

#if defined(Q_OS_ANDROID)
#include <QCoreApplication>
#include <QJniEnvironment>
#include <QJniObject>
#include <QMetaObject>
#include <jni.h>
#endif

#include "log.h"

using namespace mu::appshell;
using namespace muse;

namespace {
QString defaultSavePath()
{
    const QString dir = QDir::homePath() + "/scores";
    QDir().mkpath(dir);
    return dir + "/Unnamed-" + QString::number(QDateTime::currentMSecsSinceEpoch()) + ".mscz";
}

bool hasScoreSuffix(const QString& path)
{
    const QString suffix = QFileInfo(path).suffix().toLower();
    return suffix == "mscz" || suffix == "mscx" || suffix == "mscs";
}

void saveProjectTo(muse::async::Asyncable* owner,
                   const std::shared_ptr<mu::project::ISaveProjectScenario>& saveScenario,
                   const QString& path, std::function<void(const muse::Ret&)> onDone)
{
    saveScenario->saveProject(muse::io::path_t(path.toStdString()))
        .onResolve(owner, [onDone](const muse::Ret& ret) { onDone(ret); });
}
}

QList<AndroidCommandBar*> AndroidCommandBar::s_instances;
qreal AndroidCommandBar::s_nativeBottomInset = 0;
qreal AndroidCommandBar::s_nativeTopInset = 0;
qreal AndroidCommandBar::s_nativeLeftInset = 0;
qreal AndroidCommandBar::s_nativeRightInset = 0;

AndroidCommandBar::AndroidCommandBar(QObject* parent)
    : QObject(parent), Contextable(muse::iocCtxForQmlObject(this))
{
    s_instances.append(this);
}

AndroidCommandBar::~AndroidCommandBar()
{
    s_instances.removeAll(this);
}

AndroidCommandBar* AndroidCommandBar::instance()
{
    return s_instances.isEmpty() ? nullptr : s_instances.constLast();
}

bool AndroidCommandBar::nativeShellMode() const
{
    //! NOTE main() sets this before the QML engine loads when the native
    //! Android shell started the Activity.
    static const bool enabled = qEnvironmentVariableIsSet("MUSE_NATIVE_SHELL");
    return enabled;
}

void AndroidCommandBar::dispatch(const QString& commandCode)
{
    if (commandCode.isEmpty()) {
        return;
    }

    trace("dispatch " + commandCode);

    //! NOTE Commands registered for the UI (the aliases the toolbars use) are
    //! expected as a query; a bare Command only reaches API commands.
    commandDispatcher()->dispatch(rcommand::CommandQuery(muse::UriQuery(commandCode.toStdString())));
}

void AndroidCommandBar::trace(const QString& text)
{
    __android_log_print(ANDROID_LOG_INFO, "MSMENU", "%s", text.toUtf8().constData());
}

void AndroidCommandBar::openUri(const QString& uri)
{
    if (uri.isEmpty()) {
        return;
    }

    trace("open " + uri);

    interactive()->open(muse::Uri(uri.toStdString()));
}

void AndroidCommandBar::setNativeBottomInset(qreal insetDp)
{
    if (qFuzzyCompare(s_nativeBottomInset, insetDp)) {
        return;
    }

    s_nativeBottomInset = insetDp;
    for (AndroidCommandBar* bar : s_instances) {
        emit bar->nativeBottomInsetChanged();
    }
}

void AndroidCommandBar::setNativeTopInset(qreal insetDp)
{
    if (qFuzzyCompare(s_nativeTopInset, insetDp)) {
        return;
    }

    s_nativeTopInset = insetDp;
    for (AndroidCommandBar* bar : s_instances) {
        emit bar->nativeTopInsetChanged();
    }
}

void AndroidCommandBar::setNativeLeftInset(qreal insetDp)
{
    if (qFuzzyCompare(s_nativeLeftInset, insetDp)) {
        return;
    }

    s_nativeLeftInset = insetDp;
    for (AndroidCommandBar* bar : s_instances) {
        emit bar->nativeLeftInsetChanged();
    }
}

void AndroidCommandBar::setNativeRightInset(qreal insetDp)
{
    if (qFuzzyCompare(s_nativeRightInset, insetDp)) {
        return;
    }

    s_nativeRightInset = insetDp;
    for (AndroidCommandBar* bar : s_instances) {
        emit bar->nativeRightInsetChanged();
    }
}

namespace {
//! NOTE Lifetime owner for the cloud-state subscription: onReceive keys the
//! callback by owner, and no single AndroidCommandBar instance is guaranteed
//! to outlive it (every page creates and destroys its own).
muse::async::Asyncable s_cloudStateOwner;

QMutex s_cloudUserNameMutex;
QString s_cloudUserName;

std::shared_ptr<muse::cloud::IMuseScoreComService> cloudService()
{
    return muse::modularity::globalIoc()->resolve<muse::cloud::IMuseScoreComService>("");
}

void pushCloudAccountState()
{
    const std::shared_ptr<muse::cloud::IMuseScoreComService> service = cloudService();
    if (!service) {
        return;
    }

    const auto authorization = service->authorization();
    if (!authorization) {
        return;
    }

    QString name;
    if (authorization->userAuthorized().val) {
        name = QString::fromStdString(authorization->accountInfo().userName.toStdString());
    }

    {
        const QMutexLocker locker(&s_cloudUserNameMutex);
        s_cloudUserName = name;
    }

#if defined(Q_OS_ANDROID)
    //! NOTE Same as cloudUserName: QJniObject::fromString() on an empty
    //! QString is invalid and yields a null jstring; send "" so the Kotlin
    //! non-null parameter stays valid.
    QJniObject nameObj = QJniObject::fromString(name);
    jstring jname = nullptr;
    if (nameObj.isValid()) {
        jname = nameObj.object<jstring>();
    } else {
        jname = QJniEnvironment::getJniEnv()->NewStringUTF("");
    }
    QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onUserAuthorized",
                                       "(Ljava/lang/String;)V", jname);
#endif
}

void ensureCloudStateSubscription()
{
    static bool s_connected = false;
    if (s_connected) {
        return;
    }

    const std::shared_ptr<muse::cloud::IMuseScoreComService> service = cloudService();
    if (!service) {
        return;
    }

    s_connected = true;
    service->authorization()->userAuthorized().ch.onReceive(&s_cloudStateOwner, [](const bool&) {
        pushCloudAccountState();
    });
    pushCloudAccountState();
}

#if defined(Q_OS_ANDROID)
//! NOTE The native shell has no browser contract: the OAuth authorization
//! page must render inside the app (the waydroid image has no browser), so
//! openUrl is routed back to the shell. The score Activity loads it in the
//! login web view, or falls back to a view intent on devices with a browser.
class ShellPlatformInteractive final : public muse::IPlatformInteractive
{
public:
    muse::Ret openUrl(const std::string& url) const override
    {
        return openUrl(QUrl(QString::fromStdString(url)));
    }

    muse::Ret openUrl(const QUrl& url) const override
    {
        QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onCloudOpenUrl",
                                           "(Ljava/lang/String;)V",
                                           QJniObject::fromString(url.toString()).object<jstring>());
        return muse::Ret(true);
    }

    muse::Ret isAppExists(const std::string& appIdentifier) const override
    {
        (void)appIdentifier;
        return muse::Ret(false);
    }

    muse::Ret canOpenApp(const UriQuery& uri) const override
    {
        (void)uri;
        return muse::Ret(false);
    }

    async::Promise<muse::Ret> openApp(const UriQuery& uri) const override
    {
        (void)uri;
        return async::Promise<muse::Ret>([](auto, auto reject) {
            const muse::Ret ret = make_ret(muse::Ret::Code::NotImplemented);
            return reject(ret.code(), ret.text());
        });
    }

    muse::Ret revealInFileBrowser(const io::path_t& filePath) const override
    {
        const io::path_t dirPath = io::dirpath(filePath);
        return openUrl(QUrl::fromLocalFile(dirPath.toQString()));
    }
};

//! NOTE Replace the desktop PlatformInteractive export with the shell one.
//! The interactive module registers at app setup, before any openUrl call;
//! the cloud service's injection re-resolves when the export changes, so
//! installing this right before the first signIn is enough.
void installShellPlatformInteractive()
{
    static bool s_installed = false;
    if (s_installed) {
        return;
    }
    s_installed = true;

    auto ioc = muse::modularity::globalIoc();
    ioc->unregister<muse::IPlatformInteractive>("");
    ioc->registerExport<muse::IPlatformInteractive>("androidshell", new ShellPlatformInteractive());
}
#endif
}

void AndroidCommandBar::cloudSignIn()
{
    ensureCloudStateSubscription();

#if defined(Q_OS_ANDROID)
    installShellPlatformInteractive();
#endif

    const std::shared_ptr<muse::cloud::IMuseScoreComService> service = cloudService();
    IF_ASSERT_FAILED(service) {
        return;
    }

    service->authorization()->signIn();
}

void AndroidCommandBar::cloudSignOut()
{
    ensureCloudStateSubscription();

    const std::shared_ptr<muse::cloud::IMuseScoreComService> service = cloudService();
    IF_ASSERT_FAILED(service) {
        return;
    }

    service->authorization()->signOut();
}

void AndroidCommandBar::cloudRefreshAccount()
{
    ensureCloudStateSubscription();
}

void AndroidCommandBar::cloudLoadScores()
{
    ensureCloudStateSubscription();

    const std::shared_ptr<muse::cloud::IMuseScoreComService> service = cloudService();
    IF_ASSERT_FAILED(service) {
        return;
    }

    service->downloadScoresList(30, 0)
        .onResolve(&s_cloudStateOwner, [](const muse::cloud::ScoresList& list) {
            QJsonArray array;
            for (const muse::cloud::ScoresList::Item& item : list.items) {
                QJsonObject entry;
                entry.insert(QStringLiteral("id"), item.id);
                entry.insert(QStringLiteral("title"), item.title);
                entry.insert(QStringLiteral("modified"), item.lastModified.toString(Qt::ISODate));
                entry.insert(QStringLiteral("size"), static_cast<qint64>(item.fileSize));
                array.append(entry);
            }

            const QByteArray json = QJsonDocument(array).toJson(QJsonDocument::Compact);
#if defined(Q_OS_ANDROID)
            QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onCloudScores",
                                               "(Ljava/lang/String;)V",
                                               QJniObject::fromString(QString::fromUtf8(json)).object<jstring>());
#endif
        })
        .onReject(&s_cloudStateOwner, [](int code, const std::string& msg) {
            LOGE() << "cloud score list failed: " << code << " " << QString::fromStdString(msg).toStdString();
        });
}

void AndroidCommandBar::cloudOpenScore(int scoreId, const QString& displayName)
{
    //! NOTE IOpenProjectScenario is a context interface, not a global one:
    //! resolve it through a live shell instance's context, like the instance
    //! methods openScoreFromNative do.
    AndroidCommandBar* bar = instance();
    IF_ASSERT_FAILED(bar) {
        return;
    }

    auto ctxIoc = muse::modularity::ioc(bar->iocContext());
    auto scenario = ctxIoc->resolve<project::IOpenProjectScenario>("");
    IF_ASSERT_FAILED(scenario) {
        return;
    }

    const QUrl url(QStringLiteral("musescore://open-score/%1").arg(scoreId));
    scenario->openProject(project::ProjectFile(url, displayName)).onResolve(&s_cloudStateOwner,
        [](const muse::Ret& ret) {
            if (!ret) {
                LOGE() << "cloud open failed: " << ret.toString();
            }
        });
}

QString AndroidCommandBar::cloudUserName()
{
    const QMutexLocker locker(&s_cloudUserNameMutex);
    return s_cloudUserName;
}

void AndroidCommandBar::notifyNativeTitle(const QString& title)
{
#if defined(Q_OS_ANDROID)
    QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onTitleChanged",
                                       "(Ljava/lang/String;)V",
                                       QJniObject::fromString(title).object<jstring>());
#endif
}

void AndroidCommandBar::notifyNativeNoteInput(bool active)
{
#if defined(Q_OS_ANDROID)
    QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onNoteInputChanged",
                                       "(Z)V", static_cast<jboolean>(active));
#else
    Q_UNUSED(active);
#endif
}

void AndroidCommandBar::requestPanel(int tab)
{
    trace("open panel " + QString::number(tab));
    emit panelRequested(tab);
}

void AndroidCommandBar::requestPanelClose()
{
    trace("close panel");
    emit panelCloseRequested();
}

void AndroidCommandBar::requestViewRefit()
{
    emit viewRefitRequested();
}

void AndroidCommandBar::notifyNativePanelOpened(bool opened)
{
#if defined(Q_OS_ANDROID)
    QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onPanelOpened",
                                       "(Z)V", static_cast<jboolean>(opened));
#else
    Q_UNUSED(opened);
#endif
}

void AndroidCommandBar::openScoreFromNative(const QString& path)
{
    if (path.isEmpty()) {
        return;
    }

    auto ctxIoc = muse::modularity::ioc(iocContext());
    auto session = ctxIoc->resolve<project::IProjectSession>("");
    auto openScenario = ctxIoc->resolve<project::IOpenProjectScenario>("");
    IF_ASSERT_FAILED(session && openScenario) {
        return;
    }

    auto doOpen = [this, openScenario, path]() {
        openScenario->openProject(muse::io::path_t(path.toStdString())).onResolve(this, [](const muse::Ret& ret) {
            if (!ret) {
                LOGE() << "native open failed: " << ret.toString();
            }
        });
    };

    closeOrSaveCurrentProject(doOpen);
}

void AndroidCommandBar::newScoreFromNative(const QStringList& instrumentIds)
{
    auto ctxIoc = muse::modularity::ioc(iocContext());
    auto session = ctxIoc->resolve<project::IProjectSession>("");
    IF_ASSERT_FAILED(session) {
        return;
    }

    auto createAndOpen = [this, ctxIoc, instrumentIds]() {
        auto creator = muse::modularity::globalIoc()->resolve<project::IProjectCreator>("");
        auto instrumentsRepository = muse::modularity::globalIoc()->resolve<notation::IInstrumentsRepository>("");
        auto projectSession = ctxIoc->resolve<project::IProjectSession>("");
        auto interactive = ctxIoc->resolve<muse::IInteractive>("");
        IF_ASSERT_FAILED(creator && instrumentsRepository && projectSession && interactive) {
            return;
        }

        project::ProjectCreateOptions projectOptions;
        notation::ScoreCreateOptions& scoreOptions = projectOptions.scoreOptions;
        scoreOptions.withTempo = true;
        scoreOptions.tempo.valueBpm = 120;
        scoreOptions.tempo.duration = engraving::DurationType::V_QUARTER;
        scoreOptions.globalTimesig = engraving::Fraction(4, 4);
        scoreOptions.key = engraving::Key::C;
        scoreOptions.totalMeasures = 32;
        for (const QString& id : instrumentIds) {
            if (id.isEmpty()) {
                continue;
            }
            notation::PartInstrument part;
            part.instrumentTemplate = instrumentsRepository->instrumentTemplate(muse::String::fromUtf8(id.toStdString()));
            if (!part.instrumentTemplate.isValid()) {
                LOGE() << "native new score: unknown instrument " << id.toStdString();
                continue;
            }
            scoreOptions.parts.push_back(part);
        }
        if (scoreOptions.parts.empty()) {
            LOGE() << "native new score: no valid instruments";
            return;
        }
        scoreOptions.order = instrumentsRepository->order(muse::String());

        auto project = creator->newProject(iocContext());
        muse::Ret ret = project->createNew(projectOptions);
        if (!ret) {
            LOGE() << "native new score failed: " << ret.toString();
            return;
        }
        projectSession->setProject(project);
        interactive->open(muse::Uri("musescore://notation"));
    };

    closeOrSaveCurrentProject(createAndOpen);
}

void AndroidCommandBar::saveScoreFromNative(const QString& fallbackPath)
{
    auto ctxIoc = muse::modularity::ioc(iocContext());
    auto session = ctxIoc->resolve<project::IProjectSession>("");
    auto saveScenario = ctxIoc->resolve<project::ISaveProjectScenario>("");
    IF_ASSERT_FAILED(session && saveScenario) {
        return;
    }
    auto project = session->project();
    if (!project) {
        return;
    }
    QString path = QString::fromStdString(project->path().toStdString());
    if (!hasScoreSuffix(path)) {
        path = fallbackPath.isEmpty() ? defaultSavePath() : fallbackPath;
    }
    saveProjectTo(this, saveScenario, path, [path](const muse::Ret& ret) {
        if (!ret) {
            LOGE() << "native save failed: " << ret.toString();
            return;
        }
#if defined(Q_OS_ANDROID)
        QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onScoreSaved",
                                           "(Ljava/lang/String;)V",
                                           QJniObject::fromString(path).object<jstring>());
#endif
    });
}

void AndroidCommandBar::closeOrSaveCurrentProject(const std::function<void()>& next)
{
    auto ctxIoc = muse::modularity::ioc(iocContext());
    auto session = ctxIoc->resolve<project::IProjectSession>("");
    auto saveScenario = ctxIoc->resolve<project::ISaveProjectScenario>("");
    IF_ASSERT_FAILED(session) {
        return;
    }
    auto project = session->project();
    if (!project) {
        next();
        return;
    }
    if ((!project->isNeedSave() && !project->isNewlyCreated()) || !saveScenario) {
        session->setProject(nullptr);
        next();
        return;
    }

    QString path = QString::fromStdString(project->path().toStdString());
    if (!hasScoreSuffix(path)) {
        path = defaultSavePath();
    }
    saveProjectTo(this, saveScenario, path, [this, session, path, next](const muse::Ret& ret) {
        if (!ret) {
            LOGE() << "native auto-save failed, keeping the current score: " << ret.toString();
            return;
        }
#if defined(Q_OS_ANDROID)
        QJniObject::callStaticMethod<void>("me/lakitu/musescore/EngineBridge", "onBackgroundScoreSaved",
                                           "(Ljava/lang/String;)V",
                                           QJniObject::fromString(path).object<jstring>());
#endif
        session->setProject(nullptr);
        next();
    });
}

#if defined(Q_OS_ANDROID)
extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_dispatchCommand(JNIEnv* env, jclass, jstring jcommand)
{
    if (!jcommand) {
        return;
    }

    const char* utf8 = env->GetStringUTFChars(jcommand, nullptr);
    if (!utf8) {
        return;
    }

    const QString command = QString::fromUtf8(utf8);
    env->ReleaseStringUTFChars(jcommand, utf8);

    QMetaObject::invokeMethod(qApp, [command]() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->dispatch(command);
        } else {
            qWarning() << "EngineBridge: no AndroidCommandBar instance";
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_setBottomInsetDp(JNIEnv* env, jclass, jfloat dp)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, [dp]() {
        AndroidCommandBar::setNativeBottomInset(dp);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_setTopInsetDp(JNIEnv* env, jclass, jfloat dp)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, [dp]() {
        AndroidCommandBar::setNativeTopInset(dp);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_setLeftInsetDp(JNIEnv* env, jclass, jfloat dp)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, [dp]() {
        AndroidCommandBar::setNativeLeftInset(dp);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_setRightInsetDp(JNIEnv* env, jclass, jfloat dp)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, [dp]() {
        AndroidCommandBar::setNativeRightInset(dp);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_shutdown(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    //! NOTE The QtActivity lifecycle blocks the Android main thread in
    //! terminateQtNativeApplication until the Qt event loop has returned.
    //! When the Android front end finishes the score Activity the Qt event
    //! loop has to be asked to quit, otherwise the main thread never returns.
    QMetaObject::invokeMethod(qApp, []() {
        //! NOTE exit() is unconditional, while quit() only works when Qt's
        //! internal in_exec flag is set, which it is not for this host.
        QCoreApplication::exit(0);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_openScore(JNIEnv* env, jclass, jstring jpath)
{
    if (!jpath) {
        return;
    }
    const char* utf8 = env->GetStringUTFChars(jpath, nullptr);
    if (!utf8) {
        return;
    }
    const QString path = QString::fromUtf8(utf8);
    env->ReleaseStringUTFChars(jpath, utf8);
    QMetaObject::invokeMethod(qApp, [path]() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->openScoreFromNative(path);
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_newScore(JNIEnv* env, jclass, jstring jids)
{
    if (!jids) {
        return;
    }
    const char* utf8 = env->GetStringUTFChars(jids, nullptr);
    if (!utf8) {
        return;
    }
    const QString joined = QString::fromUtf8(utf8);
    env->ReleaseStringUTFChars(jids, utf8);
    QMetaObject::invokeMethod(qApp, [joined]() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->newScoreFromNative(joined.split('\n', Qt::SkipEmptyParts));
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_saveScore(JNIEnv* env, jclass, jstring jfallback)
{
    QString fallback;
    if (jfallback) {
        const char* utf8 = env->GetStringUTFChars(jfallback, nullptr);
        if (utf8) {
            fallback = QString::fromUtf8(utf8);
            env->ReleaseStringUTFChars(jfallback, utf8);
        }
    }
    QMetaObject::invokeMethod(qApp, [fallback]() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->saveScoreFromNative(fallback);
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_applyTheme(JNIEnv* env, jclass, jstring jcode)
{
    if (!jcode) {
        return;
    }
    const char* utf8 = env->GetStringUTFChars(jcode, nullptr);
    if (!utf8) {
        return;
    }
    const QString code = QString::fromUtf8(utf8);
    env->ReleaseStringUTFChars(jcode, utf8);
    QMetaObject::invokeMethod(qApp, [code]() {
        auto config = muse::modularity::globalIoc()->resolve<muse::ui::IUiConfiguration>("");
        if (config) {
            config->setCurrentTheme(muse::ui::ThemeCode(code.toStdString()));
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_openPanel(JNIEnv* env, jclass, jint tab)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, [tab]() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->requestPanel(tab);
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_closePanel(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->requestPanelClose();
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_notifyViewRefit(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        if (AndroidCommandBar* bar = AndroidCommandBar::instance()) {
            bar->requestViewRefit();
        }
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_cloudSignIn(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        AndroidCommandBar::cloudSignIn();
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_cloudSignOut(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        AndroidCommandBar::cloudSignOut();
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_cloudRefreshAccount(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        AndroidCommandBar::cloudRefreshAccount();
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_cloudLoadScores(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    QMetaObject::invokeMethod(qApp, []() {
        AndroidCommandBar::cloudLoadScores();
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT void JNICALL Java_me_lakitu_musescore_EngineBridge_cloudOpenScore(JNIEnv* env, jclass,
                                                                                       jint scoreId, jstring jtitle)
{
    QString title;
    if (jtitle) {
        const char* utf8 = env->GetStringUTFChars(jtitle, nullptr);
        if (utf8) {
            title = QString::fromUtf8(utf8);
            env->ReleaseStringUTFChars(jtitle, utf8);
        }
    }
    QMetaObject::invokeMethod(qApp, [scoreId, title]() {
        AndroidCommandBar::cloudOpenScore(scoreId, title);
    }, Qt::QueuedConnection);
}

extern "C" JNIEXPORT jstring JNICALL Java_me_lakitu_musescore_EngineBridge_cloudUserName(JNIEnv* env, jclass)
{
    const QString name = AndroidCommandBar::cloudUserName();
    // QJniObject::fromString() on an empty QString is invalid and yields a
    // null jstring, which Kotlin treats as a non-null String violation.
    if (name.isEmpty()) {
        return env->NewStringUTF("");
    }
    //! NOTE Return through NewStringUTF, not QJniObject::fromString(): the
    //! latter would build a temporary QJniObject whose destructor drops the
    //! local ref before the caller reads it, so Kotlin receives a dangling
    //! (effectively empty) jstring and the home screen shows "not signed in"
    //! even though the engine holds a valid session.
    return env->NewStringUTF(name.toUtf8().constData());
}

extern "C" JNIEXPORT jboolean JNICALL Java_me_lakitu_musescore_EngineBridge_cloudEngineReady(JNIEnv* env, jclass)
{
    Q_UNUSED(env);
    //! NOTE The cloud commands are queued onto the Qt loop and only run once
    //! the engine has fully started (modules registered, QML scene created).
    //! The shell polls this before issuing a cloud command.
    return AndroidCommandBar::instance() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL Java_me_lakitu_musescore_EngineBridge_playbackStateJson(JNIEnv* env, jclass)
{
    //! NOTE Snapshot of the playback state for the native transport bar
    //! (measure/beat, position, tempo, metronome, loop). The bar polls it on
    //! the UI thread; the controller getters are plain state reads, same as
    //! the QML toolbar model does.
    AndroidCommandBar* bar = AndroidCommandBar::instance();
    if (!bar) {
        return env->NewStringUTF("{}");
    }
    auto ctxIoc = muse::modularity::ioc(bar->iocContext());
    auto playback = ctxIoc->resolve<mu::playback::IPlaybackController>("");
    if (!playback) {
        return env->NewStringUTF("{}");
    }

    QJsonObject obj;
    const mu::engraving::MeasureBeat beat = playback->currentBeat();
    obj.insert("measure", beat.measureIndex + 1);
    obj.insert("maxMeasure", beat.maxMeasureIndex + 1);
    obj.insert("beat", static_cast<int>(beat.beat) + 1);
    obj.insert("maxBeat", beat.maxBeatIndex + 1);
    obj.insert("timeSecs", static_cast<qint64>(playback->playbackPosition()));
    const mu::notation::Tempo tempo = playback->currentTempo();
    obj.insert("bpm", tempo.valueBpm);
    obj.insert("playing", playback->isPlaying());
    obj.insert("loop", playback->isLoopEnabled());
    // INotationConfiguration is a global interface (GlobalInject everywhere),
    // so it resolves from the global ioc, not the context one.
    auto notationConfig = muse::modularity::globalIoc()->resolve<mu::notation::INotationConfiguration>("");
    if (notationConfig) {
        obj.insert("metronome", notationConfig->isMetronomeEnabled());
    }
    const QByteArray json = QJsonDocument(obj).toJson(QJsonDocument::Compact);
    return env->NewStringUTF(json.constData());
}

namespace {
const char* durationTypeName(mu::engraving::DurationType type)
{
    switch (type) {
    case mu::engraving::DurationType::V_WHOLE: return "whole";
    case mu::engraving::DurationType::V_HALF: return "half";
    case mu::engraving::DurationType::V_QUARTER: return "quarter";
    case mu::engraving::DurationType::V_EIGHTH: return "eighth";
    case mu::engraving::DurationType::V_16TH: return "16th";
    case mu::engraving::DurationType::V_32ND: return "32nd";
    default: return "";
    }
}

const char* accidentalTypeName(mu::engraving::AccidentalType type)
{
    switch (type) {
    case mu::engraving::AccidentalType::FLAT2: return "flat2";
    case mu::engraving::AccidentalType::FLAT: return "flat";
    case mu::engraving::AccidentalType::NATURAL: return "natural";
    case mu::engraving::AccidentalType::SHARP: return "sharp";
    case mu::engraving::AccidentalType::SHARP2: return "sharp2";
    default: return "";
    }
}
}

extern "C" JNIEXPORT jstring JNICALL Java_me_lakitu_musescore_EngineBridge_noteInputStateJson(JNIEnv* env, jclass)
{
    //! NOTE Snapshot of the note input state for the native note pad
    //! (duration, dots, rest, accidental, tie, slur). Same state the QML
    //! NoteInputBar binds its checked items to.
    AndroidCommandBar* bar = AndroidCommandBar::instance();
    if (!bar) {
        return env->NewStringUTF("{}");
    }
    auto ctxIoc = muse::modularity::ioc(bar->iocContext());
    auto commands = ctxIoc->resolve<mu::notation::INotationCommandsController>("");
    if (!commands) {
        return env->NewStringUTF("{}");
    }

    QJsonObject obj;
    obj.insert("duration", durationTypeName(commands->currentDurationType()));
    obj.insert("dots", commands->currentDotCount());
    obj.insert("rest", commands->currentIsRest());
    obj.insert("accidental", accidentalTypeName(commands->currentAccidentalType()));
    obj.insert("tie", commands->selectionHasTie());
    obj.insert("slur", commands->selectionHasSlur());
    const QByteArray json = QJsonDocument(obj).toJson(QJsonDocument::Compact);
    return env->NewStringUTF(json.constData());
}
#endif
