package wayfarer.procgen.clusters;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.procgen.Constellation;

public class ClusterData {

    public final int index;
    /** Direction from the core, in degrees. */
    public final float angle;
    public final Vector2f location;

    public Constellation constellation;
    public String name;
    public final List<StarSystemAPI> systems = new ArrayList<StarSystemAPI>();

    public final List<String> hqFactions = new ArrayList<String>();
    /** Factions that get a share of the cluster's planets and stations. Pirates come in through the pirate pass instead. */
    public final List<String> shareFactions = new ArrayList<String>();
    public final List<ClusterEntity> markets = new ArrayList<ClusterEntity>();

    public ClusterData(int index, float angle, Vector2f location) {
        this.index = index;
        this.angle = angle;
        this.location = location;
    }
}
