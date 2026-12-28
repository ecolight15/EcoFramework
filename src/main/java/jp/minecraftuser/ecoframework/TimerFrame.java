
package jp.minecraftuser.ecoframework;

import java.util.logging.Logger;
import jp.minecraftuser.ecoframework.iface.Manageable;
import jp.minecraftuser.ecoframework.iface.ReloadNotifiable;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * タイマー共通フレームワーククラス
 * @author ecolight
 */
public abstract class TimerFrame extends BukkitRunnable implements ReloadNotifiable, Manageable {
    protected final String name;
    protected final Logger log;
    protected final PluginFrame plg;
    protected final ConfigFrame conf;
    protected final Player player;
    protected ManagerFrame manager = null;

    /**
     * コンストラクタ
     * @param plg_ プラグインインスタンス
     * @param name_ 名前
     */
    public TimerFrame(PluginFrame plg_, String name_) {
        plg = plg_;
        name = name_;
        log = plg.getLogger();
        conf = plg.getDefaultConfig();
        manager = plg.getManager();
        player = null;
    }

    /**
     * コンストラクタ
     * @param plg_ プラグインインスタンス
     * @param name_ 名前
     * @param player_ プレイヤーインスタンス
     */
    public TimerFrame(PluginFrame plg_, Player player_, String name_) {
        plg = plg_;
        name = name_;
        log = plg.getLogger();
        conf = plg.getDefaultConfig();
        manager = plg.getManager();
        player = player_;
    }

    /**
     * 名前取得
     * @return 名前
     */
    public String getName() {
        return name;
    }

    /**
     * スケジュール済みの場合のみキャンセルする。
     * 未スケジュールの場合は継承先の後処理を呼び出す。
     */
    protected final synchronized void cancelIfScheduled() {
        try {
            // BukkitRunnableは未スケジュールの場合、状態の問い合わせでも例外を返す。
            getTaskId();
        } catch (IllegalStateException notScheduled) {
            onUnscheduledStop();
            return;
        }
        cancel();
    }

    /**
     * 未スケジュールのタイマーを停止する際の後処理。
     */
    protected void onUnscheduledStop() {
        // optional method
    }

    /**
     * マネージャー登録処理
     * @param manager_ マネージャーフレームインスタンス
     */
    @Override
    public void registerManager(ManagerFrame manager_) {
        manager = manager_;
    }

}
