package com.zerok.invasion;

import java.util.List;
import java.util.Locale;

/**
 * Unit table. The numbers are Zero-K's own (units/*.lua). Conversion to Minecraft
 * happens in the accessor methods so the whole game can be rebalanced in one place.
 */
public enum UnitType {
    //             name                 health cost  speed  sight  bp   chassis          w     h     turret
    COMMANDER     ("Strike Commander",   4200, 1200,  43.5f, 500, 10f,  Chassis.BOT,     1.6f, 3.3f, "stomach",
                    new Weapon(Kind.BEAM, 72, 1, 0.5f, 330, 12, 0, "laser")),

    CONJURER      ("Conjurer",            600,  120,  54f,   375, 5f,   Chassis.BOT,     1.2f, 2.3f, "chest", null),
    GLAIVE        ("Glaive",              230,   65, 115.5f, 560, 0,    Chassis.BOT,     0.9f, 1.8f, "chest",
                    new Weapon(Kind.BULLET, 10.5f, 3, 0.3f, 185, 8, 500, "emg")),
    RONIN         ("Ronin",               400,   90,  84f,   523, 0,    Chassis.BOT,     1.2f, 2.2f, "turner",
                    new Weapon(Kind.ROCKET, 180, 1, 3.5f, 455, 48, 200, "rocket")),
    REAVER        ("Reaver",              820,  210,  52.5f, 350, 0,    Chassis.BOT,     1.5f, 2.3f, "chest",
                    new Weapon(Kind.BULLET, 45, 3, 0.5f, 270, 96, 580, "heavy_emg")),
    KNIGHT        ("Knight",             2500,  350,  51f,   385, 0,    Chassis.BOT,     1.8f, 3.0f, "chest",
                    new Weapon(Kind.LIGHTNING, 230, 1, 2.2f, 340, 8, 0, "lightning")),

    MASON         ("Mason",              1000,  120,  69f,   300, 5f,   Chassis.ROVER,   1.8f, 1.7f, "turret", null),
    DART          ("Dart",                120,   40, 152.7f, 660, 0,    Chassis.ROVER,   0.9f, 1.2f, "turretbase",
                    new Weapon(Kind.PULSE, 32, 1, 1.0f, 150, 24, 0, "pulse")),
    SCORCHER      ("Scorcher",            480,  130, 111f,   560, 0,    Chassis.ROVER,   1.6f, 1.0f, "turret",
                    new Weapon(Kind.HEAT, 150, 1, 0.5f, 262, 20, 0, "heatray")),
    RIPPER        ("Ripper",             1020,  240,  63f,   350, 0,    Chassis.ROVER,   1.8f, 1.5f, "turret",
                    new Weapon(Kind.SHELL, 250, 1, 1.77f, 285, 144, 750, "impulse")),
    RAVAGER       ("Ravager",            2200,  250,  88.5f, 385, 0,    Chassis.ROVER,   2.0f, 1.4f, "turret",
                    new Weapon(Kind.SHELL, 210, 1, 2.0f, 320, 32, 245, "cannon")),
    BADGER        ("Badger",              450,  270,  55.5f, 660, 0,    Chassis.ROVER,   1.8f, 1.2f, "swivel",
                    new Weapon(Kind.MINE, 180, 1, 5.6f, 750, 96, 500, "arty")),

    CONCH         ("Conch",              1000,  150,  54f,   375, 7.5f, Chassis.AMPH,    1.4f, 2.0f, "torso", null),
    DUCK          ("Duck",                360,   80,  93f,   560, 0,    Chassis.AMPH,    1.3f, 1.8f, "torso",
                    new Weapon(Kind.ROCKET, 130, 1, 2.0f, 232, 32, 220, "missile")),
    SCALLOP       ("Scallop",            1200,  260,  51f,   430, 0,    Chassis.AMPH,    1.6f, 2.0f, "torso",
                    new Weapon(Kind.BULLET, 28, 4, 0.966f, 285, 64, 880, "shotgun")),
    BUOY          ("Buoy",               1250,  280,  51f,   500, 0,    Chassis.AMPH,    1.8f, 2.3f, "head",
                    new Weapon(Kind.DISRUPT, 150, 1, 1.8f, 450, 32, 300, "disrupt")),
    GRIZZLY       ("Grizzly",            8700, 1900,  45f,   660, 0,    Chassis.AMPH,    2.6f, 3.5f, "turret",
                    new Weapon(Kind.BEAM, 1500, 1, 6.0f, 600, 14, 0, "laser")),

    CLOAK_FACTORY ("Cloakbot Factory",   4000,  700,  0,     273, 10f,  Chassis.BUILDING, 5.0f, 4.0f, "", null),
    ROVER_FACTORY ("Rover Assembly",     4000,  700,  0,     273, 10f,  Chassis.BUILDING, 6.0f, 3.0f, "", null),
    AMPH_FACTORY  ("Amphbot Factory",    4000,  700,  0,     273, 10f,  Chassis.BUILDING, 4.0f, 3.5f, "turret", null),
    SOLAR         ("Solar Collector",     600,   70,  0,     273, 0,    Chassis.BUILDING, 3.5f, 2.6f, "", null),
    MEX           ("Metal Extractor",     560,   85,  0,     273, 0,    Chassis.BUILDING, 2.5f, 2.0f, "", null),

    WRECK         ("Wreckage",            150,    0,  0,       0, 0,    Chassis.BUILDING, 1.6f, 0.5f, "", null);

    public enum Chassis { BOT, ROVER, AMPH, BUILDING }
    public enum Kind { BULLET, SHELL, ROCKET, MINE, DISRUPT, BEAM, HEAT, LIGHTNING, PULSE, TORPEDO }

    /** Zero-K values: damage per projectile, seconds, elmos, elmos per second. */
    public record Weapon(Kind kind, float damage, int shots, float reload, float range, float aoe, float velocity, String sound) {
        public float mcDamage()      { return damage / 15f; }
        public int reloadTicks()     { return Math.max(2, Math.round(reload * 20)); }
        public double mcRange()      { return range / 20.0; }
        public double mcBlast()      { return Math.min(aoe / 32.0, 3.5); }
        public double mcVelocity()   { return Math.min(velocity / 16.0 / 20.0, 2.5); }
        public boolean isHitscan()   { return kind == Kind.BEAM || kind == Kind.HEAT || kind == Kind.LIGHTNING || kind == Kind.PULSE; }
    }

    public final String displayName;
    public final float zkHealth, cost, zkSpeed, zkSight, buildPower;
    public final Chassis chassis;
    public final float width, height;
    public final String turretPiece;
    public final Weapon weapon;

    UnitType(String displayName, float zkHealth, float cost, float zkSpeed, float zkSight, float buildPower,
             Chassis chassis, float width, float height, String turretPiece, Weapon weapon) {
        this.displayName = displayName;
        this.zkHealth = zkHealth;
        this.cost = cost;
        this.zkSpeed = zkSpeed;
        this.zkSight = zkSight;
        this.buildPower = buildPower;
        this.chassis = chassis;
        this.width = width;
        this.height = height;
        this.turretPiece = turretPiece;
        this.weapon = weapon;
    }

    public String id()            { return name().toLowerCase(Locale.ROOT); }
    public boolean isBuilding()   { return chassis == Chassis.BUILDING; }
    public boolean isAmphibious() { return chassis == Chassis.AMPH; }
    public boolean isBuilder()    { return !isBuilding() && buildPower > 0; }
    public boolean isFactory()    { return this == CLOAK_FACTORY || this == ROVER_FACTORY || this == AMPH_FACTORY; }
    public boolean isCombat()     { return !isBuilding() && !isBuilder() && this != COMMANDER; }

    public double mcHealth()      { return this == WRECK ? 12 : Math.max(8, Math.min(580, zkHealth / 15.0)); }
    public double mcSight()       { return Math.min(40, zkSight / 16.0); }
    /** Ground mobs move at roughly 43 * attribute^2 blocks per second. */
    public double mcSpeed()       { return Math.sqrt(zkSpeed / 24.0 / 43.0); }

    public List<UnitType> roster() {
        return switch (this) {
            case CLOAK_FACTORY -> List.of(CONJURER, GLAIVE, RONIN, REAVER, KNIGHT);
            case ROVER_FACTORY -> List.of(MASON, DART, SCORCHER, RIPPER, RAVAGER, BADGER);
            case AMPH_FACTORY  -> List.of(CONCH, DUCK, SCALLOP, BUOY, GRIZZLY);
            default            -> List.of();
        };
    }
}
