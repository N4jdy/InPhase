package at.mci.inphase.model;

import androidx.annotation.Keep;

@Keep
public class User {
    public static final String ROLE_ATHLETE = "Athlete";
    public static final String ROLE_COACH = "Coach";

    private String userID;
    private String name;
    private String email;
    private String role; // ROLE_ATHLETE or ROLE_COACH; fixed after sign-up (Firestore rules)
    private String teamID; // fixed after sign-up (Firestore rules)
    private String joinCode; // team code an athlete signed up with; proves team membership to the rules

    // Optional profile details
    private long birthDate; // Timestamp
    private int height;
    private double weight;

    // Required by Firebase: empty default constructor
    public User() {
    }

    public User(String userID, String name, String email, String role, String teamID) {
        this.userID = userID;
        this.name = name;
        this.email = email;
        this.role = role;
        this.teamID = teamID;
    }

    // Getters and setters
    public String getUserID() { return userID; }
    public void setUserID(String userID) { this.userID = userID; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public String getTeamID() { return teamID; }
    public void setTeamID(String teamID) { this.teamID = teamID; }

    public String getJoinCode() { return joinCode; }
    public void setJoinCode(String joinCode) { this.joinCode = joinCode; }

    public long getBirthDate() { return birthDate; }
    public void setBirthDate(long birthDate) { this.birthDate = birthDate; }

    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = height; }

    public double getWeight() { return weight; }
    public void setWeight(double weight) { this.weight = weight; }
}