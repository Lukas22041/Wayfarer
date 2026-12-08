/*
 * Based on ExerelinProcGen.ProcGenEntity from Nexerelin by Histidine (https://github.com/Histidine91/Nexerelin),
 * used with permission. Changes for Wayfarer are marked with "Wayfarer:" comments.
 * See LICENSE.txt for Nexerelin's MIT license notice.
 */
package wayfarer.procgen.clusters;

import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;

public class ClusterEntity {

    public enum EntityType {
        PLANET, MOON, STATION
    }

    public String name = "";
    public SectorEntityToken entity;
    public String planetType = "";
    public float desirability = 0;
    public boolean isCapital = false;
    public boolean isHQ = false;
    public EntityType type = EntityType.PLANET;
    public StarSystemAPI starSystem;
    public SectorEntityToken primary;
    public CampaignTerrainAPI terrain;
    public MarketAPI market;
    public int numProductiveIndustries = 0;
    public int numBonuses = 0;
    // Wayfarer: the cluster the entity belongs to
    public ClusterData cluster;

    public ClusterEntity(SectorEntityToken entity) {
        this.entity = entity;
    }

    public static ClusterEntity create(SectorEntityToken token, ClusterData cluster) {
        ClusterEntity data = new ClusterEntity(token);
        PlanetAPI planet = null;
        if (token instanceof PlanetAPI) planet = (PlanetAPI) token;
        data.name = token.getName();
        data.type = planet != null ? (planet.isMoon() ? EntityType.MOON : EntityType.PLANET) : EntityType.STATION;
        data.market = token.getMarket();
        if (planet != null) data.planetType = planet.getTypeId();
        data.primary = token.getOrbitFocus();
        data.starSystem = token.getStarSystem();
        data.cluster = cluster;
        return data;
    }
}
