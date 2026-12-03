package src.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import src.model.ChangeLog;
import src.model.ChangeLogEntry;
import src.model.ConsumableItem;
import src.model.Container;
import src.model.ContainerCollection;
import src.model.InventoryManager;
import src.model.Item;
import src.model.Lab;
import src.model.Member;
import src.model.MemberManager;
import src.model.ReusableItem;
import src.model.Room;
import src.storage.ChangeLogFileManager;
import src.storage.LabFileManager;
import src.storage.MemberFileManager;


// Connects the graphical interface to lab data and the member database.
public class AppController {
    private Lab currentLab;
    private InventoryManager inventoryManager;
    private final List<Member> members;
    // R8.1: The system shall display user management functions only to authorized Administrators. 
    // R9.1: The system shall display user management functions only to authorized Administrators.
    private final Map<Member, Boolean> activeSessions;
    private boolean setupRequired;
    // Sample inventory is opt-in and never written to the laboratory file. REMINDER: THIS IS TEMPORARY. MARIO DO NOT FORGET.
    private final boolean demoMode = Boolean.getBoolean("ulims.demo");

    public AppController() {
        members = new ArrayList<>();
        // Only members authenticated through login() can receive administrator permissions.
        activeSessions = new IdentityHashMap<>();

        // R1.1: The system shall determine whether initial setup has been completed when ULIMS is launched. Check to see if an existing lab AND at least one administrator indicate that one-time setup has been completd. Checks both just in case.
        Path labFile = Paths.get("lab_data.txt");
        Path memberFile = Paths.get("members.txt");
        boolean labExists = Files.exists(labFile);
        boolean membersExist = Files.exists(memberFile);

        if (!labExists && !membersExist) {
            // First run: Main.java shows LabSetupScreen.
            setupRequired = true;
            currentLab = null;
            return;
        }

        // A half-created lab is not a new installation. Stop so it doesnt break the system.
        //R1.8: If setup of the lab fails due to invalid data files, the system shall display an error message and refuse to proceed.
        if (!labExists || !membersExist) {
            throw new IllegalStateException(
                "Incomplete lab setup: lab_data.txt and members.txt must both exist."
            );
        }

        currentLab = LabFileManager.loadLab();
        members.addAll(MemberFileManager.readMembers());

        if (currentLab == null || members.isEmpty()) {
            throw new IllegalStateException("Saved laboratory or member data could not be loaded.");
        }

        boolean hasAdministrator = false;
        for (Member member : members) {
            if (member.isAdmin()) {
                hasAdministrator = true;
                break;
            }
        }
        if (!hasAdministrator) {
            throw new IllegalStateException("Saved member database has no administrator.");
        }

        setupRequired = false;

        // Use the saved lab and real authorized members for authentication.
        // ONLY REPLACE THE IN-MEMORY INVENTORY WHEN RUNNING A DEMO. DO NOT DO THIS ANY OTHER TIME. DEMO ONLY. DO NOT FORGET.
        if (demoMode) {
            currentLab = createDefaultLab(currentLab.getName());
        }

        inventoryManager = new InventoryManager(currentLab, new ChangeLog(), new LabFileManager());
    }

    public boolean isDemoMode() {
        return demoMode;
    }

    // R1.1: The system shall determine whether initial setup has been completed when ULIMS is launched. 
    public boolean isSetupRequired() {
        return setupRequired;
    }

    
    // R1.2: If initial setup has not been completed, the system shall create a new lab.
    // R1.3: The system shall prompt an initial administrator ID when creating a new lab. 
    // R1.4: The system shall create an account with the initial administrator ID stored in the lab member database. 
    // R1.5: The system shall create an empty inventory structure when creating a new lab. 
    public void initializeLab(String labName, String administratorId) {
        if (!setupRequired) {
            throw new IllegalStateException("Initial setup has already been completed.");
        }

        // Say no to drugs (Say no to empty fields), so you always know who you are (so there is always an identity)
        if (labName == null || labName.trim().isEmpty() || administratorId == null || administratorId.trim().isEmpty()) {
            throw new IllegalArgumentException("Lab name and administrator Student ID are required.");
        }

        // The existing data files are line-based and member fields use '|'.
        // Reject extra "|" that would corrupt information
        if (administratorId.contains("|") || administratorId.contains("\n") || administratorId.contains("\r") || labName.contains("\n") || labName.contains("\r")) {
            throw new IllegalArgumentException("Lab name and Student ID contain invalid characters.");
        }

        // R1.2: If initial setup has not been completed, the system shall create a new lab. 
        // R1.5: The system shall create an empty inventory structure when creating a new lab. 
        // No sample containers, inventory items, or users are added.
        Lab newLab = new Lab(labName.trim());

        // R1.4: The system shall create an account with the initial administrator ID stored in the lab member database. 
        List<Member> initialMembers = new ArrayList<>();
        initialMembers.add(new Member(
            administratorId.trim(), "Initial Administrator", true
        ));

        // Only save after both files are considered valid imputs. If the second save fails, then delete the two files so the next launch can get a retry
        if (!LabFileManager.saveLab(newLab)) {
            throw new IllegalStateException("Could not save the new laboratory.");
        }
        if (!MemberFileManager.writeMembers(initialMembers)) {
            try {
                Files.deleteIfExists(Paths.get("lab_data.txt"));
                Files.deleteIfExists(Paths.get("members.txt"));
            } catch (IOException ignored) {
                // Original error is reported below; staff may need to fix disk permissions.
            }
            throw new IllegalStateException("Could not save the initial administrator.");
        }

        // Only commit the new state in memory once both files are saved.
        currentLab = newLab;
        inventoryManager = new InventoryManager(currentLab, new ChangeLog(), new LabFileManager());
        members.clear();
        members.addAll(initialMembers);
        setupRequired = false;
    }

    // R2.2: The system shall require the User to enter their Student ID.
    // R2.3: The system shall verify the Student ID against the Lab Member Database to determine whether the user is authorized.
    // R8.8: The system shall permit newly authorized users to log into ULIMS using their Student ID.
    // R8.9: The system shall deny access to users whose authorization has been removed. 
    // R9.7: The system shall apply new user permissions at the next target user login to the system.
    // Session instances are tracked by identity to prevent callers from forging an administrator account simply by constructing a Member object.
    public synchronized Member login(String studentId) {
        if (setupRequired || studentId == null || studentId.trim().isEmpty()) {
            return null;
        }
        if (!MemberFileManager.isDatabaseAccessible()) {
            throw new IllegalStateException("Member database is not available.");
        }
        Member stored = MemberFileManager.findMemberByStudentId(studentId.trim());
        if (stored == null || findCurrentMember(stored.getStudentID()) == null) {
            return null;
        }
        Member loggedIn = new Member(stored.getStudentID(), stored.getName(), stored.isAdmin());
        activeSessions.put(loggedIn, loggedIn.isAdmin());
        return loggedIn;
    }

    // End the actual session, not merely the visible Swing window.
    public synchronized void logout(Member member) {
        activeSessions.remove(member);
    }

    // R2.4: The system shall determine whether the authorized Student ID has Member or Administrator permissions.
    // R8.1: The system shall display user management functions only to authorized Administrators
    // R9.1: The system shall display user management functions only to authorized Administrators
    // Demoting an active administrator removes their privileges immediately.
    public synchronized boolean hasAdminPermission(Member member) {
        if (member == null || !Boolean.TRUE.equals(activeSessions.get(member))) {
            return false;
        }
        Member current = findCurrentMember(member.getStudentID());
        return current != null && current.isAdmin();
    }

    // Access checks should stay in the controller. DO NOT MOVE PLEASE
    // R8.1: The system shall display user management functions only to authorized Administrators. 
    // R9.1: The system shall display user management functions only to authorized Administrators
    // hiding a GUI button alone is not a security boundary.
    public void requireAdmin(Member member) {
        if (!hasAdminPermission(member)) {
            throw new SecurityException("Administrator privileges are required.");
        }
    }

    // Provide the GUI a read-only snapshot, not the controller's internal list.
    public synchronized List<Member> getMembers() {
        return new MemberManager(members).getMembers();
    }

    // R8.10: The system shall record successful user management changes in the system's change log. 
    public synchronized List<ChangeLogEntry> getChangeLogEntries(Member administrator) {
        requireAdmin(administrator);
        return Collections.unmodifiableList(ChangeLogFileManager.loadEntries());
    }

    // R8.3: The system shall allow an Administrator to manually authorize a new user using their Student ID. 
    // R8.4: The system shall prevent an Administrator from adding a Student ID that is already authorized. 
    // R8.7: The system shall update the user's authorization status in the Lab Member Database when a valid management action is confirmed.
    public synchronized Member addMember(Member administrator, String studentId, String name,
            boolean makeAdministrator) {
        final Member[] added = new Member[1];
        saveMemberChange(administrator, "USER_ADDED", "Added Student ID " + safe(studentId) + (makeAdministrator ? " as Administrator" : " as Member"), manager -> { added[0] = manager.addMember(studentId, name, makeAdministrator); });
        return added[0];
    }

    // R8.5:The system shall allow an Administrator to remove an existing user's authorization using their Student ID. 
    // R8.6: The system shall prevent an Administrator from removing a Student ID that is not currently authorized. 
    // R8.7: The system shall update the user's authorization status in the Lab Member Database when a valid management action is confirmed.
    // R8.9: The system shall deny access to users whose authorization has been removed.
    public synchronized void removeMember(Member administrator, String studentId) {
        saveMemberChange(administrator, "USER_REMOVED", "Removed Student ID " + safe(studentId), manager -> manager.removeMember(studentId));
    }

    // R9.3: The system shall only allow promotion of users which currently possess member permissions.
    // R9.6: The system shall update the lab member database with new user permissions when an action is successful. 
    // R9.7: The system shall apply new user permissions at the next target user login to the system.
    public synchronized void promoteMember(Member administrator, String studentId) {
        saveMemberChange(administrator, "USER_PROMOTED", "Promoted Student ID " + safe(studentId), manager -> manager.promoteMember(studentId));
    }

    // R9.4: The system shall only allow demotion of users which currently possess administrator permissions. 
    // R9.5: The system shall prevent the demotion of an administrator if after the action there are zero administrators remaining. 
    // R9.6: The system shall update the lab member database with new user permissions when an action is successful.
    // R9.7: The system shall apply new user permissions at the next target user login to the system.
    public synchronized void demoteMember(Member administrator, String studentId) {
        saveMemberChange(administrator, "USER_DEMOTED", "Demoted Student ID " + safe(studentId), manager -> manager.demoteMember(studentId));
    }

    // R8.1: The system shall display user management functions only to authorized Administrators. 
    // R9.1: The system shall display user management functions only to authorized Administrators. 
    // R8.7: The system shall update the user's authorization status in the Lab Member Database when a valid management action is confirmed.
    // R9.6: The system shall update the lab member database with new user permissions when an action is successful.
    // R8.10: The system shall record successful user management changes in the system's change log.
    // General: Compute an independent candidate list first. If saving the log fails, attempt to restore the previous member file before reporting error.
    private void saveMemberChange(Member administrator, String action, String details, Consumer<MemberManager> change) {
        requireAdmin(administrator);
        List<Member> previous = new MemberManager(members).getMembers();
        MemberManager pending = new MemberManager(members);
        change.accept(pending);
        List<Member> updated = pending.getMembers();

        if (!MemberFileManager.writeMembers(updated)) {
            throw new IllegalStateException("Could not save the member database.");
        }

        ChangeLogEntry entry = new ChangeLogEntry(OffsetDateTime.now().toString(),
                administrator.getStudentID(), action, details);
        if (!ChangeLogFileManager.appendEntry(entry)) {
            if (!MemberFileManager.writeMembers(previous)) {
                throw new IllegalStateException( "Could not record the change and could not restore the member database. " + "The administrator must repair the files before continuing." );
            }
            throw new IllegalStateException("Could not write to the change log. No change was saved.");
        }

        members.clear();
        members.addAll(updated);
    }

    //match admin check but for non admin-only functions
    //more insurace of security other than just obsfucation
    public synchronized void requireLogin(Member member) {
        if(member == null || !activeSessions.containsKey(member) || findCurrentMember(member.getStudentID()) == null) {
            throw new SecurityException("You must be logged in to do this.");
        }
    }

    //call after every successful change to the lab to save and reload (in case of failure) for persistence
    private void saveInventoryChange(Member actor, String action, String details) {
        if(demoMode) { //demo inventory not written to the save file
            return;
        }

        //assess failure case and undo change if cannot be saved
        if(!LabFileManager.saveLab(currentLab)) {
            reloadLab();
            throw new IllegalStateException("Could not save inventory. The change was undone from the saved state.");
        }

        //log the change that occurs after saving
        ChangeLogEntry entry = new ChangeLogEntry(OffsetDateTime.now().toString(), actor.getStudentID(), action, details);
        if(!ChangeLogFileManager.appendEntry(entry)) {
            throw new IllegalStateException("The change was saved but could not be written to the change log.");
        }
    }

    //replace the in-memory lab with the latest saved copy
    private void reloadLab() {
        Lab saved = LabFileManager.loadLab();
        if(saved == null) {
            throw new IllegalStateException("The inventory file could not be reloaded.");
        }
        
        //restore lab from save file
        currentLab = saved;
        inventoryManager = new InventoryManager(currentLab, new ChangeLog(), new LabFileManager());
    }

    //R7.5: The system shall remove the selected item from the inventory database when the Administrator confirms the removal.
    //R7.6: The system shall record the removal action in the system's change log.
    public synchronized void removeItem(Member admin, Item item) {
        requireAdmin(admin); // this type of change requires admin permissions

        if(item == null || !inventoryManager.removeItem(item, admin.getStudentID())) { //block invalid items, perform removal
            throw new IllegalArgumentException("The selected item could not be removed.");
        }

        saveInventoryChange(admin, "ITEM_REMOVED", "Removed " + item.getName() + " (ID " + item.getItemID() + ")"); //log the action
    }


    //validate container names before storing them in the inventory
    private String validateContainerName(String name) {
        if(name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a valid container name.");
        }

        String newName = name.trim();

        //prevent characters that would damage the saved inventory structure
        if(newName.contains("|") || newName.contains("/") || newName.contains("\\") || newName.contains("\n") || newName.contains("\r")) {
            throw new IllegalArgumentException("Container name contains invalid characters.");
        }

        return newName;
    }

    //R10: Allow Administrators to create new rooms in the laboratory.
    public synchronized Room addRoom(Member admin, String name) {
        requireAdmin(admin);

        //validate the entered room name
        String roomName = validateContainerName(name);

        //create the room using the existing inventory manager
        Room room = inventoryManager.createRoom(roomName, admin.getStudentID());

        if(room == null) {
            throw new IllegalArgumentException("The room could not be created.");
        }

        //save the updated laboratory and record the operation
        saveInventoryChange(admin, "ROOM_ADDED","Added room " + room.getName() + " (ID " + room.getRoomID() + ")");
        return room;
    }

    //R10: Allow Administrators to create container collections inside existing rooms.
    public synchronized ContainerCollection addContainerCollection(Member admin, Room room, String name) {
        requireAdmin(admin);

        //verify that the selected parent room exists in the laboratory
        if(room == null || !currentLab.getRooms().contains(room)) {
            throw new IllegalArgumentException("Select an existing room.");
        }

        //validate the new collection name
        String collectionName = validateContainerName(name);

        //create the collection inside its selected room
        ContainerCollection collection = inventoryManager.createCollection(room, collectionName, admin.getStudentID());

        if(collection == null) {
            throw new IllegalArgumentException("The container collection could not be created.");
        }

        //save the new collection and record the operation
        saveInventoryChange(admin, "COLLECTION_ADDED", "Added collection " + collection.getName() + " (ID " + collection.getCollectionID() + ") to " + room.getPath());
        return collection;
    }

    //R10.3: The system shall allow Administrators to create new containers within the existing laboratory structure.
    //R10.4: The system shall validate the required container parent information before adding a new container.
    public synchronized Container addContainerToRoom(Member admin, Room room, String name) {
        requireAdmin(admin);

        //verify that the selected room belongs to the laboratory
        if(room == null || !currentLab.getRooms().contains(room)) {
            throw new IllegalArgumentException("Select an existing room.");
        }

        String containerName = validateContainerName(name);

        //create the new container within the selected room
        Container container = inventoryManager.createContainerInRoom(room, containerName, admin.getStudentID());

        if(container == null) {
            throw new IllegalArgumentException("The container could not be created.");
        }

        //R10.12: Update the stored container information.
        //R10.13: Record successful changes in the system's change log.
        saveInventoryChange(admin, "CONTAINER_ADDED", "Added container " + container.getName() + " (ID " + container.getContainerID() + ") to " + room.getPath());
        return container;
    }

    //R10.3: Allow Administrators to create containers inside existing collections.
    //R10.4: Validate the selected parent collection.
    public synchronized Container addContainerToCollection(Member admin, ContainerCollection collection, String name) {
        requireAdmin(admin);

        //verify that the selected collection belongs to the laboratory
        if(collection == null || collection.getParentRoom() == null) {
            throw new IllegalArgumentException("Select an existing container collection.");
        }

        Room parentRoom = collection.getParentRoom();

        if(!currentLab.getRooms().contains(parentRoom)
                || !parentRoom.getCollections().contains(collection)) {
            throw new IllegalArgumentException("The selected collection does not exist in the laboratory.");
        }

        String containerName = validateContainerName(name);

        //create the new container within the selected collection
        Container container = inventoryManager.createContainerInCollection(collection, containerName, admin.getStudentID());

        if(container == null) {
            throw new IllegalArgumentException("The container could not be created.");
        }

        //save the updated inventory and record the operation
        saveInventoryChange(admin, "CONTAINER_ADDED", "Added container " + container.getName() + " (ID " + container.getContainerID() + ") to " + collection.getPath());
        return container;
    }

    //R10.5: The system shall allow Administrators to modify existing containers.
    //R10.12: The system shall update the stored container information when a valid action is confirmed.
    public synchronized void renameContainer(Member admin, Container container, String name) {
        requireAdmin(admin);

        //verify that the container belongs to the laboratory
        if(!inventoryManager.isContainerInLab(container)) {
            throw new IllegalArgumentException("The selected container does not exist in the laboratory.");
        }

        String newName = validateContainerName(name);
        String previousName = container.getName();

        if(previousName.equals(newName)) {
            throw new IllegalArgumentException("The container already has that name.");
        }

        //perform the name change
        if(!inventoryManager.renameContainer(container, newName, admin.getStudentID())) {
            throw new IllegalArgumentException("The container could not be renamed.");
        }

        //save the updated name and record the operation
        saveInventoryChange(admin, "CONTAINER_RENAMED", "Renamed container " + previousName + " to " + newName + " (ID " + container.getContainerID() + ")");
    }

    //R10.7: The system shall verify that a selected container is empty before allowing its removal.
    //R10.8: The system shall prevent removal of a container containing inventory items.
    //R10.9: The system shall notify the Administrator when a container cannot be removed because it contains items.
    public synchronized void removeContainer(Member admin, Container container) {
        requireAdmin(admin);

        //verify that the selected container belongs to the laboratory
        if(!inventoryManager.isContainerInLab(container)) {
            throw new IllegalArgumentException("The selected container does not exist in the laboratory.");
        }

        //do not allow containers containing items to be deleted
        if(!container.isEmpty()) {
            throw new IllegalStateException("The container is not empty. Move or remove its items before deleting it.");
        }

        String containerPath = container.getPath();
        int containerID = container.getContainerID();

        //remove the empty container from its room or collection
        if(!inventoryManager.removeContainer(container, admin.getStudentID())) {
            throw new IllegalArgumentException("The container could not be removed.");
        }

        //save the updated inventory and record the removal
        saveInventoryChange(admin, "CONTAINER_REMOVED", "Removed empty container " + containerPath + " (ID " + containerID + ")");
    }

    //R10: Allow Administrators to rename existing container collections.
    public synchronized void renameContainerCollection(Member admin,
            ContainerCollection collection, String name) {

        requireAdmin(admin);

        //verify that the collection belongs to the current laboratory
        if(collection == null || collection.getParentRoom() == null
                || !currentLab.getRooms().contains(collection.getParentRoom())
                || !collection.getParentRoom().getCollections().contains(collection)) {
            throw new IllegalArgumentException("The selected container collection does not exist in the laboratory.");
        }

        //validate the new name
        String newName = validateContainerName(name);
        String previousName = collection.getName();

        if(previousName.equals(newName)) {
            throw new IllegalArgumentException("The container collection already has that name.");
        }

        //rename the collection
        if(!collection.setName(newName)) {
            throw new IllegalArgumentException("The container collection could not be renamed.");
        }

        //save and log the change
        saveInventoryChange(admin, "COLLECTION_RENAMED", "Renamed collection " + previousName + " to " + newName + " (ID " + collection.getCollectionID() + ")");
    }

    //R10: Allow Administrators to remove empty container collections.
    public synchronized void removeContainerCollection(Member admin, ContainerCollection collection) {

        requireAdmin(admin);

        //verify that the collection belongs to the current laboratory
        if(collection == null || collection.getParentRoom() == null || !currentLab.getRooms().contains(collection.getParentRoom()) || !collection.getParentRoom().getCollections().contains(collection)) {
            throw new IllegalArgumentException("The selected container collection does not exist in the laboratory.");
        }

        //prevent deletion of collections containing containers
        if(!collection.isEmpty()) {
            throw new IllegalStateException("This container collection still contains containers. " + "Remove all containers before deleting the collection.");
        }

        //store information before deleting the collection
        String collectionPath = collection.getPath();
        int collectionID = collection.getCollectionID();

        //use the existing inventory manager removal method
        if(!inventoryManager.removeCollection(collection, admin.getStudentID())) {
            throw new IllegalArgumentException( "The container collection could not be removed.");
        }

        //save and log the removal
        saveInventoryChange(admin, "COLLECTION_REMOVED", "Removed empty collection " + collectionPath + " (ID " + collectionID + ")");
    }

    //R10: Allow Administrators to rename existing rooms.
    public synchronized void renameRoom(Member admin, Room room, String name) {
        requireAdmin(admin);

        //verify that the room exists in the current laboratory
        if(room == null || !currentLab.getRooms().contains(room)) {
            throw new IllegalArgumentException( "The selected room does not exist in the laboratory.");
        }

        //validate the new room name
        String newName = validateContainerName(name);
        String previousName = room.getName();

        if(previousName.equals(newName)) {
            throw new IllegalArgumentException( "The room already has that name.");
        }

        //rename the room
        if(!room.setName(newName)) {
            throw new IllegalArgumentException( "The room could not be renamed.");
        }

        //save the updated inventory and log the operation
        saveInventoryChange(admin, "ROOM_RENAMED", "Renamed room " + previousName + " to " + newName + " (ID " + room.getRoomID() + ")");
    }

    //R10: Allow Administrators to remove empty rooms.
    public synchronized void removeRoom(Member admin, Room room) {
        requireAdmin(admin);

        //verify that the room exists in the current laboratory
        if(room == null || !currentLab.getRooms().contains(room)) {
            throw new IllegalArgumentException( "The selected room does not exist in the laboratory.");
        }

        //prevent removal of rooms that contain collections or containers
        if(!room.isEmpty()) {
            throw new IllegalStateException( "This room contains containers or container collections. " + "Remove them before deleting the room.");
        }

        //save the room information before deletion
        String roomPath = room.getPath();
        int roomID = room.getRoomID();

        //remove the room using the existing inventory manager
        if(!inventoryManager.removeRoom(room, admin.getStudentID())) {
            throw new IllegalArgumentException( "The room could not be removed.");
        }

        //save the updated inventory and log the removal
        saveInventoryChange(admin, "ROOM_REMOVED", "Removed empty room " + roomPath + " (ID " + roomID + ")");
    }


    //R4.5: The system shall record the selected item as checked out when the User confirms a valid checkout.
    //R4.6: The system shall associate the recorded checkout with the Student ID of the User performing the action.
    //R4.7: The system shall update the selected item's availability status in the inventory database after a successful checkout.
    public synchronized void checkOutItem(Member member, ReusableItem item) {
        requireLogin(member);

        //verify that a reusable item was selected
        if(item == null) {
            throw new IllegalArgumentException("Select a reusable item to check out.");
        }

        //prevent an item from being checked out multiple times
        if(item.isCheckedOut()) {
            throw new IllegalStateException("This item is already checked out.");
        }

        //perform the checkout operation
        if(!inventoryManager.checkOutItem(item, member.getStudentID())) {
            throw new IllegalArgumentException("The selected item could not be checked out.");
        }

        //save the updated inventory and record the action in the change log
        saveInventoryChange(member, "ITEM_CHECKED_OUT", "Checked out " + item.getName() + " (ID " + item.getItemID() + ") to Student ID " + member.getStudentID());
    }

    //R4.14: The system shall remove the selected item's checked-out status when the User confirms a valid check-in.
    //R4.15: The system shall update the inventory database to record the returned item as available after a successful check-in.
    public synchronized void checkInItem(Member member, ReusableItem item) {
        requireLogin(member);

        //verify that a reusable item was selected
        if(item == null) {
            throw new IllegalArgumentException("Select a reusable item to check in.");
        }

        //prevent an item from being checked in if it is already available
        if(!item.isCheckedOut()) {
            throw new IllegalStateException("This item is not currently checked out.");
        }

        //save the previous holder before clearing the checkout information
        String previousHolder = item.getHolderID();

        //perform the check-in operation
        if(!inventoryManager.checkInItem(item, member.getStudentID())) {
            throw new IllegalArgumentException("The selected item could not be checked in.");
        }

        //save the updated inventory and record the action in the change log
        saveInventoryChange(member, "ITEM_CHECKED_IN", "Checked in " + item.getName() + " (ID " + item.getItemID() + ") previously held by Student ID " + previousHolder);
    }

    //R6.2: The system shall allow Users to enter the required information for a new inventory item.
    //R6.3: The system shall prompt Users to select an existing container as the item's storage location.
    //R6.9: The system shall prevent an item from being added if its quantity is less than zero.
    //R6.10: The system shall prevent an item from being added if its selected container does not exist.
    //R6.11: The system shall store the new item's information, quantity, unit of measurement, location, and optional low-stock threshold in the inventory database.
    public synchronized ConsumableItem addConsumableItem(Member member, Container container, String name, String description, double quantity, String unit, Double lowStockThreshold) {
        requireLogin(member);

        //verify that the required information was provided
        if(name == null || name.trim().isEmpty() || unit == null || unit.trim().isEmpty()) {
            throw new IllegalArgumentException("Item name and unit of measurement are required.");
        }

        if(container == null) {
            throw new IllegalArgumentException("Select a container for the new item.");
        }

        //prevent invalid characters from corrupting the inventory save file
        String itemDescription = description == null ? "" : description.trim();

        for(String value : new String[]{name, itemDescription, unit}) {
            if(value.contains("|") || value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("Item information contains invalid characters.");
            }
        }

        //R6.6: The system shall support whole-number quantities for discrete items.
        //R6.7: The system shall support decimal quantities for non-discrete consumables.
        if(Double.isNaN(quantity) || Double.isInfinite(quantity) || quantity < 0) {
            throw new IllegalArgumentException("Quantity must be a valid number greater than or equal to zero.");
        }

        String itemUnit = unit.trim();

        //prevent decimal quantities for items measured in whole pieces
        boolean discrete = itemUnit.equalsIgnoreCase("pieces") || itemUnit.equalsIgnoreCase("tips") || itemUnit.equalsIgnoreCase("units");

        if(discrete && quantity != Math.floor(quantity)) {
            throw new IllegalArgumentException("This unit requires a whole-number quantity.");
        }

        //R6.8: The system shall allow Users to establish an optional low-stock threshold when adding an item.
        if(lowStockThreshold != null) {
            if(Double.isNaN(lowStockThreshold) || Double.isInfinite(lowStockThreshold) || lowStockThreshold < 0) {
                throw new IllegalArgumentException("Low-stock threshold must be a valid non-negative number.");
            }

            if(discrete && lowStockThreshold != Math.floor(lowStockThreshold)) {
                throw new IllegalArgumentException("Low-stock threshold must be a whole number for this unit.");
            }
        }

        //create the item in the selected container
        ConsumableItem item = inventoryManager.createConsumableItem(container, name.trim(), member.getStudentID());

        if(item == null) {
            throw new IllegalArgumentException("The selected container does not exist in the laboratory.");
        }

        //store the entered item information
        if(!itemDescription.isEmpty()) {
            item.setDescription(itemDescription);
        }

        item.setQuantity(quantity);
        item.setUnit(itemUnit);

        if(lowStockThreshold != null) {
            item.setLowStockThreshold(lowStockThreshold);
        }

        //save the updated inventory and record the change
        saveInventoryChange(member, "ITEM_ADDED", "Added consumable item " + item.getName() + " (ID " + item.getItemID() + ") to " + container.getPath());

        return item;
    }

    //R6.2: The system shall allow Users to enter the required information for a new inventory item.
    //R6.3: The system shall prompt Users to select an existing container as the item's storage location.
    //R6.10: The system shall prevent an item from being added if its selected container does not exist.
    //R6.11: The system shall store the new item's information and location in the inventory database.
    
    public synchronized ReusableItem addReusableItem(Member member, Container container, String name, String description) {
        requireLogin(member);

        //verify that required information was provided
        if(name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Item name is required.");
        }

        if(container == null) {
            throw new IllegalArgumentException("Select a container for the new item.");
        }

        //prevent invalid characters from corrupting the inventory save file
        String itemDescription = description == null ? "" : description.trim();

        for(String value : new String[]{name, itemDescription}) {
            if(value.contains("|") || value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("Item information contains invalid characters.");
            }
        }

        //create a reusable item within the selected container
        ReusableItem item = inventoryManager.createReusableItem(container, name.trim(), member.getStudentID());

        if(item == null) {
            throw new IllegalArgumentException("The selected container does not exist in the laboratory.");
        }

        //store the description if one was provided
        if(!itemDescription.isEmpty()) {
            item.setDescription(itemDescription);
        }

        //save the updated inventory and record the change
        saveInventoryChange(member, "ITEM_ADDED", "Added reusable item " + item.getName() + " (ID " + item.getItemID() + ") to " + container.getPath());

        return item;
    }

    //R5.2: The system shall allow authorized Users and Administrators to modify the value for the quantity of an existing inventory item.
    //R5.5: The system shall prevent quantity adjustments that would cause an item's stored quantity to fall below zero.
    //R5.6: The system shall validate the requested quantity adjustment before updating the inventory database.
    //R5.7: The system shall update the item's stored quantity when a valid adjustment is performed.
    //R5.9: The system shall compare the updated quantity against the item's established low-stock threshold, if one exists.
    //returns true when the item is now at or below its low-stock threshold
    public synchronized boolean changeQuantity(Member member, ConsumableItem item, double amount) {
        requireLogin(member);

        //R5.6: Prevent decimal adjustments for discrete consumables.
        if(item == null) {
            throw new IllegalArgumentException("Select a consumable item first.");
        }

        String unit = item.getUnit() == null ? "" : item.getUnit().trim();

        boolean discrete = unit.equalsIgnoreCase("pieces")
                || unit.equalsIgnoreCase("tips")
                || unit.equalsIgnoreCase("units");

        if(discrete && Double.isFinite(amount)
                && amount != Math.floor(amount)) {
            throw new IllegalArgumentException(
                    "This item is measured in " + unit
                    + ". Quantity changes must be whole numbers.");
        }


        //check for input errors before performing operation
        if(Double.isNaN(amount) || Double.isInfinite(amount) || amount == 0) {
            throw new IllegalArgumentException("Enter a positive or negative number to adjust the quantity by.");
        }
        if(item.getQuantity() + amount < 0) {
            throw new IllegalArgumentException("Only " + item.getQuantity() + " " + item.getUnit() + " in stock. Quantity cannot go below 0.");
        }

        //perform quantity change operation
        double originalQ = item.getQuantity();

        if(!inventoryManager.changeQuantity(item, amount, member.getStudentID())) {
            throw new IllegalArgumentException("The quantity change operation could not be completed.");
        }

        //save and log the change to the inventory
        saveInventoryChange(member, "QUANTITY_CHANGED", item.getName() + " (ID " + item.getItemID() + ") changed from " + originalQ + " to " + item.getQuantity() + " " + item.getUnit());

        return item.isLowStock();
    }

    // Normalize optional values included in human-readable audit details.
    private String safe(String input) {
        return input == null ? "" : input.trim();
    }

    // Match a session against the latest in-memory account and role state.
    private Member findCurrentMember(String studentId) {
        if (studentId == null) {
            return null;
        }
        for (Member member : members) {
            if (member.getStudentID().equalsIgnoreCase(studentId.trim())) {
                return member;
            }
        }
        return null;
    }

    public Lab getCurrentLab() {
        return currentLab;
    }

    // DON'T TOUCH THE DANG SEARCH APIs. THEY ARE NEEDED BY SEARCHPANEL.
    // I touched them >:)
    public List<Item> getAllItems() {
        List<Item> items = new ArrayList<>();
        if (currentLab == null) {
            return items;
        }
        for (Room room : currentLab.getRooms()) {
            for (Container container : room.getContainers()) {
                items.addAll(container.getItems());
            }
            for (ContainerCollection collection : room.getCollections()) {
                for (Container container : collection.getContainers()) {
                    items.addAll(container.getItems());
                }
            }
        }
        return items;
    }

    public List<Item> searchItems(String query) {
        if (query == null || query.trim().isEmpty()) {
            return getAllItems();
        }
        String term = query.trim().toLowerCase(Locale.ROOT);
        List<Item> matches = new ArrayList<>();
        for (Item item : getAllItems()) {
            String name = item.getName() == null ? "" : item.getName();
            String path = item.getPath() == null ? "" : item.getPath();
            if (name.toLowerCase(Locale.ROOT).contains(term) || path.toLowerCase(Locale.ROOT).contains(term)) {
                matches.add(item);
            }
        }
        return matches;
    }

    // Existing helper preserved for compatibility with the rest of the project.
    // UC8/UC9 changes use saveMemberChange() so validation and logging are always applied.
    public boolean saveMembers() {
        return MemberFileManager.writeMembers(members);
    }

    // DEMO DEFAULT LAB: NOT INTENDED TO BE REALIZED. DELETE BEFORE FINISHING PROJECT
    private Lab createDefaultLab(String name) {
        Lab lab = new Lab(name);
        Room room = new Room(lab.generateID(), "Room 101", lab);
        lab.addRoom(room);

        // Include both supported storage paths so the GUI can show
        ContainerCollection supplies = new ContainerCollection(lab.generateID(), "General Supplies", room);
        room.addCollection(supplies);
        Container shelf = new Container(lab.generateID(), "Shelf A", supplies);
        supplies.addContainer(shelf);
        Container bench = new Container(lab.generateID(), "Bench 1", room);
        room.addContainer(bench);

        ConsumableItem tips = new ConsumableItem(lab.generateID(), "Pipette Tips", shelf);
        tips.setQuantity(150);
        tips.setUnit("tips");
        tips.setDescription("Disposable pipette tips for sample transfer.");
        shelf.addItem(tips);

        ConsumableItem ethanol = new ConsumableItem(lab.generateID(), "Ethanol", bench);
        ethanol.setQuantity(4.5);
        ethanol.setUnit("L");
        ethanol.setDescription("Laboratory grade ethanol.");
        bench.addItem(ethanol);

        ReusableItem cylinder = new ReusableItem(lab.generateID(), "10 mL Graduated Cylinder", shelf);
        cylinder.setDescription("Glass cylinder for measuring liquids.");
        shelf.addItem(cylinder);
        return lab;
    }
}
