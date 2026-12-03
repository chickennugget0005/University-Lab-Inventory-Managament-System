package src.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import src.controller.AppController;
import src.model.ConsumableItem;
import src.model.Container;
import src.model.ContainerCollection;
import src.model.Item;
import src.model.Lab;
import src.model.Member;
import src.model.ReusableItem;
import src.model.Room;
import java.awt.GridLayout;
import java.util.ArrayList;
import javax.swing.JComboBox;
import javax.swing.JTextField;
import javax.swing.tree.DefaultTreeModel;

//Main inventory workspace for authenticated members and administrators.
public class MainScreen extends JFrame {
    private static final long serialVersionUID = 1L;

    public MainScreen(Member member, AppController controller) {
        setTitle("ULIMS - Inventory");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        // default window dimensions.
        setSize(1150, 650);
        setMinimumSize(new Dimension(850, 480));
        setLocationRelativeTo(null);

        // Show the logged-in identity and role so access differences are visible.
        String role = controller.hasAdminPermission(member) ? "Administrator" : "Member";
        JLabel heading = new JLabel(controller.getCurrentLab().getName() + " | " + role + " | " + member.getStudentID() + (controller.isDemoMode() ? " | SAMPLE INVENTORY MODE" : ""));
        heading.setFont(new Font("SansSerif", Font.BOLD, 17));
        heading.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 12));
        
        // Use the same detail panel for search results and tree selections. This never needs to read inventory files
        ItemDetailPanel detailPanel = new ItemDetailPanel();
        SearchPanel searchPanel = new SearchPanel(controller, detailPanel);

        //operational logic for quantity adjustment within the detail panel
        //occurs when the adjust quantity button is pressed
        detailPanel.addAdjustQuantityListener(event -> {
            //sort out selected items that do not allow quantity adjustment
            Item item = detailPanel.getItem();
            if(!(item instanceof ConsumableItem)) {
                return;
            }

            ConsumableItem consumable = (ConsumableItem) item;

            //prompt the user for the adjustment to be made to quantity
            String input = JOptionPane.showInputDialog(this, "Current Quantity: " + consumable.getQuantity() + " " + consumable.getUnit() + "\n\nEnter the amount to add (ex. 6.7) or remove (ex. -7.6):", "Adjust Quantity: " + consumable.getName(), JOptionPane.QUESTION_MESSAGE);
            if(input == null) { //operation cancelled
                return;
            }

            //attempt to parse user input as an adjustment amount
            double amount;
            try {
                amount = Double.parseDouble(input.trim());
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, "The value you entered was not a number.", "Adjust Quantity", JOptionPane.ERROR_MESSAGE);
                return;
            }

            //attempt to perform the operation with a valid input
            try {
                boolean lowStock = controller.changeQuantity(member, consumable, amount);
                
                //notification of success
                String message = consumable.getName() + " now has " + consumable.getQuantity() + " " + consumable.getUnit() + ".";

                //append low stock indicator if necessary
                if(lowStock) {
                    message += "\n\nLOW STOCK: at or below the threshold of " + consumable.getLowStockThreshold() + " " + consumable.getUnit() + ".";
                }

                JOptionPane.showMessageDialog(this, message, "Adjust Quantity", JOptionPane.INFORMATION_MESSAGE);
            } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
                //display error messages for unsuccessful operations and the reasons for each error
                JOptionPane.showMessageDialog(this, e.getMessage(), "Adjust Quantity", JOptionPane.ERROR_MESSAGE);
            }

            //refresh the GUI to reflect inventory changes
            refresh(member, controller);
        });


        //operational logic for checking reusable items in and out
        //R4.5: The system shall record the selected item as checked out when the User confirms a valid checkout.
        //R4.14: The system shall remove the selected item's checked-out status when the User confirms a valid check-in.
        detailPanel.addCheckInOutListener(event -> {
            //verify that the selected item is reusable
            Item item = detailPanel.getItem();

            if(!(item instanceof ReusableItem)) {
                return;
            }

            ReusableItem reusable = (ReusableItem) item;

            //determine whether the item needs to be checked in or out
            boolean checkedOut = reusable.isCheckedOut();

            String action;
            String message;

            if(checkedOut) {
                action = "Check In";
                message = "Check in " + reusable.getName() + "?\n\n" + "ID: " + reusable.getItemID() + "\n" + "Currently checked out to: " + reusable.getHolderID();
            } else {
                action = "Check Out";
                message = "Check out " + reusable.getName() + "?\n\n" + "ID: " + reusable.getItemID() + "\n" + "Student ID: " + member.getStudentID();
            }

            //request confirmation before proceeding
            int choice = JOptionPane.showConfirmDialog(this, message, action, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);

            if(choice != JOptionPane.YES_OPTION) {
                return;
            }

            //perform the operation using the existing controller methods
            try {
                if(checkedOut) {
                    controller.checkInItem(member, reusable);

                    JOptionPane.showMessageDialog(this, reusable.getName() + " was successfully checked in.", "Check In", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    controller.checkOutItem(member, reusable);

                    JOptionPane.showMessageDialog(this, reusable.getName() + " was successfully checked out to " + member.getStudentID() + ".", "Check Out", JOptionPane.INFORMATION_MESSAGE);
                }

                //refresh the GUI to display the updated availability
                refresh(member, controller);

            } catch(IllegalArgumentException | IllegalStateException | SecurityException e) {
                //notify the user if the operation cannot be completed
                JOptionPane.showMessageDialog(this, e.getMessage(), action, JOptionPane.ERROR_MESSAGE);
            }
        });

        //use the node's actual type to determine whether it can expand. (rooms, container collections, and containers get a folder icon, items get a file icon)
        JTree tree = new JTree(new DefaultTreeModel(
                buildTree(controller.getCurrentLab()), true));

        //show expand/collapse controls for every structural node
        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);

        tree.addTreeSelectionListener(event -> {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node == null) return;
            Object value = node.getUserObject();
            if (value instanceof InventoryNode) {
                Object object = ((InventoryNode) value).object;
                if (object instanceof Item) detailPanel.setItem((Item) object);
                else detailPanel.clear();
            }
        });
        //show the laboratory root, but leave rooms collapsed initially
        tree.expandRow(0); // This has all the rooms collapsed intitially, so the user can expand them as needed.
        // If you want to expand all rooms initially, you can use the following code instead:
        // for (int index = 0; index < tree.getRowCount(); index++) tree.expandRow(index);
        // TODO: Consider adding a "Expand All" button for convenience.
        JPanel treePanel = new JPanel(new BorderLayout());
        treePanel.setBorder(BorderFactory.createTitledBorder("Laboratory Structure"));
        treePanel.add(new JScrollPane(tree), BorderLayout.CENTER);
        treePanel.setPreferredSize(new Dimension(280, 400));

        JSplitPane searchAndDetails = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, searchPanel, detailPanel);
        searchAndDetails.setResizeWeight(0.48);
        JSplitPane body = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treePanel, searchAndDetails);
        body.setResizeWeight(0.25);
        add(body, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));

        //R6.1: The system shall display the add-item interface when an authorized User selects the add-item function.
        JButton addItem = new JButton("Add Item");
        addItem.addActionListener(event -> {
            addItem(member, controller);
        });
        controls.add(addItem);

        // R2.5: The system shall allow an authorized User to access ULIMS with Administrator-only functionalities disabled. 
        // Check the Admin role again when opening an admin window, not only when drawing it.
        // FINISH ASAP THE TWO SCREENS ARE PREVIEWS AND ARE NOT FINISHED
        if (controller.hasAdminPermission(member)) {
            JButton manage = new JButton("Manage Users (Preview)");
            manage.addActionListener(event -> {
                controller.requireAdmin(member);
                new UserManagementScreen(controller, member).setVisible(true);
            });
            controls.add(manage);

            JButton log = new JButton("Change Log (Preview)");
            log.addActionListener(event -> {
                controller.requireAdmin(member);
                new ChangeLogScreen(controller, member).setVisible(true);
            });
            controls.add(log);

            //add the item removal button only from the perspective of an admin
            JButton removeItem = new JButton("Remove Item");
            removeItem.addActionListener(event -> {
                Item item = detailPanel.getItem();
                if(item == null) {
                    JOptionPane.showMessageDialog(this, "Select an item first.", "Remove Item", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                
                //confirm via dialog before removing selected item
                int choice = JOptionPane.showConfirmDialog(this, "Remove this item?\n\nName: " + item.getName() + "\nID: " + item.getItemID() + "\nLocation: " + item.getPath(), "Confirm Removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if(choice != JOptionPane.YES_OPTION) {
                    return;
                }

                //perform action and report status
                try {
                    controller.removeItem(member, item);
                    JOptionPane.showMessageDialog(this, item.getName() + " was removed.", "Remove Item", JOptionPane.INFORMATION_MESSAGE);
                } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
                    JOptionPane.showMessageDialog(this, e.getMessage(), "Remove Item", JOptionPane.ERROR_MESSAGE);
                }

                refresh(member, controller);
            });
            controls.add(removeItem);

            //R10.1: The system shall display container management functions only to Administrators.
            //R10.2: The system shall provide a container management interface.
            JButton manageContainersButton = new JButton("Manage Structure");

            manageContainersButton.addActionListener(event -> {
                manageContainers(member, controller, tree);
            });

            controls.add(manageContainersButton);

        }

        JButton logout = new JButton("Logout");
        logout.addActionListener(event -> {
            // Dispose child windows so admin previews cannot stay open after logout.
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                if (window != this && (window instanceof UserManagementScreen || window instanceof ChangeLogScreen)) window.dispose();
            }
            dispose();
            SwingUtilities.invokeLater(() -> new LoginScreen(controller).setVisible(true));
        });
        controls.add(logout);
        JPanel header = new JPanel(new BorderLayout());
        header.add(heading, BorderLayout.NORTH);
        header.add(controls, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JLabel footer = new JLabel("  Inventory items: " + controller.getAllItems().size() + (controller.isDemoMode() ? " (temporary sample data; not saved)" : ""));
        footer.setBorder(BorderFactory.createEmptyBorder(6, 6, 8, 6));
        add(footer, BorderLayout.SOUTH);

        //maximize the inventory window after it becomes visible
        SwingUtilities.invokeLater(() -> {
            setExtendedState(JFrame.MAXIMIZED_BOTH);
        });

    }

    // Build the real model hierarchy without relying on unfinished model toString methods.
    private DefaultMutableTreeNode buildTree(Lab lab) {
        DefaultMutableTreeNode root = node(lab.getName(), lab);
        for (Room room : lab.getRooms()) {
            DefaultMutableTreeNode roomNode = node(room.getName(), room);
            root.add(roomNode);
            for (ContainerCollection collection : room.getCollections()) {
                DefaultMutableTreeNode collectionNode = node(collection.getName(), collection);
                roomNode.add(collectionNode);
                for (Container container : collection.getContainers()) addContainer(collectionNode, container);
            }
            for (Container container : room.getContainers()) addContainer(roomNode, container);
        }
        return root;
    }


    //R6.1: The system shall display the add-item interface when an authorized User selects the add-item function.
    //R6.2: The system shall allow Users to enter the required information for a new inventory item.
    //R6.3: The system shall prompt Users to select an existing container as the item's storage location.
    //R6.4: The system shall prompt Users to enter an initial quantity for the new item.
    //R6.5: The system shall provide a unit field next to the quantity field for entering a unit of measurement.
    //R6.8: The system shall allow Users to establish an optional low-stock threshold when adding an item.
    private void addItem(Member member, AppController controller) {
        //gather all available containers in the laboratory
        ArrayList<Container> containers = new ArrayList<>();

        for(Room room : controller.getCurrentLab().getRooms()) {
            for(Container container : room.getContainers()) {
                containers.add(container);
            }

            for(ContainerCollection collection : room.getCollections()) {
                for(Container container : collection.getContainers()) {
                    containers.add(container);
                }
            }
        }

        //verify that a storage container exists
        if(containers.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No containers exist in the laboratory. An Administrator must create a container first.", "Add Item", JOptionPane.ERROR_MESSAGE);
            return;
        }

        //initialize item information fields
        JComboBox<String> itemType = new JComboBox<>(new String[]{"Consumable", "Reusable"});
        JTextField itemName = new JTextField();
        JTextField itemDescription = new JTextField();

        //create the container selection list
        JComboBox<String> containerSelection = new JComboBox<>();

        for(Container container : containers) {
            containerSelection.addItem(container.getPath() + " (ID " + container.getContainerID() + ")");
        }

        //initialize quantity and unit fields
        JTextField itemQuantity = new JTextField();
        JComboBox<String> itemUnit = new JComboBox<>(new String[]{"pieces", "tips", "units", "g", "kg", "mL", "L"});
        JTextField lowStockThreshold = new JTextField();

        //place the quantity and unit beside one another
        JPanel quantityPanel = new JPanel(new BorderLayout(5, 0));
        quantityPanel.add(itemQuantity, BorderLayout.CENTER);
        quantityPanel.add(itemUnit, BorderLayout.EAST);

        //disable quantity fields when creating a reusable item
        itemType.addActionListener(event -> {
            Boolean consumable = itemType.getSelectedItem().equals("Consumable");

            itemQuantity.setEnabled(consumable);
            itemUnit.setEnabled(consumable);
            lowStockThreshold.setEnabled(consumable);
        });

        //create the input interface
        JPanel form = new JPanel(new GridLayout(6, 2, 10, 10));

        form.add(new JLabel("Item Type:"));
        form.add(itemType);

        form.add(new JLabel("Item Name:"));
        form.add(itemName);

        form.add(new JLabel("Description:"));
        form.add(itemDescription);

        form.add(new JLabel("Storage Container:"));
        form.add(containerSelection);

        form.add(new JLabel("Quantity and Unit:"));
        form.add(quantityPanel);

        form.add(new JLabel("Low-Stock Threshold (Optional):"));
        form.add(lowStockThreshold);

        //display the item creation interface
        int choice = JOptionPane.showConfirmDialog(this, form, "Add New Item", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        //cancel the operation if the user does not confirm
        if(choice != JOptionPane.OK_OPTION) {
            return;
        }

        //attempt to create the item using the entered information
        try {
            Container selectedContainer = containers.get(containerSelection.getSelectedIndex());

            if(itemType.getSelectedItem().equals("Consumable")) {
                //verify that an initial quantity was entered
                if(itemQuantity.getText().trim().isEmpty()) {
                    throw new IllegalArgumentException("Enter an initial quantity for the item.");
                }

                //convert the entered quantity into a double
                double quantity = Double.parseDouble(itemQuantity.getText().trim());

                //check whether a low-stock threshold was provided
                Double threshold = null;

                if(!lowStockThreshold.getText().trim().isEmpty()) {
                    threshold = Double.parseDouble(lowStockThreshold.getText().trim());
                }

                //create the consumable item using AppController
                controller.addConsumableItem(member, selectedContainer, itemName.getText(), itemDescription.getText(), quantity, (String) itemUnit.getSelectedItem(), threshold);

            } else {
                //create the reusable item using AppController
                controller.addReusableItem(member, selectedContainer, itemName.getText(), itemDescription.getText());
            }

            //R6.12: The system shall display confirmation when the item is successfully added.
            JOptionPane.showMessageDialog(this, "Item successfully added to the inventory.", "Add Item", JOptionPane.INFORMATION_MESSAGE);

            //refresh the inventory tree and search results
            refresh(member, controller);

        } catch(NumberFormatException e) {
            //R6.14: The system shall notify the User when required information is invalid.
            JOptionPane.showMessageDialog(this, "Quantity and low-stock threshold must be valid numbers.", "Add Item", JOptionPane.ERROR_MESSAGE);

        } catch(IllegalArgumentException | IllegalStateException | SecurityException e) {
            //R6.13: The system shall notify the User when required information is missing.
            JOptionPane.showMessageDialog(this, e.getMessage(), "Add Item", JOptionPane.ERROR_MESSAGE);
        }
    }

    //R10: Manage the laboratory inventory structure.
    //Administrators may create rooms, collections, and containers.
    //Existing containers may also be renamed or removed.
    private void manageContainers(Member member, AppController controller, JTree tree) {
        try {
            controller.requireAdmin(member);

            //retrieve the currently selected inventory tree object, if any
            DefaultMutableTreeNode node =
                    (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();

            Object selected = null;

            if(node != null && node.getUserObject() instanceof InventoryNode) {
                selected = ((InventoryNode) node.getUserObject()).object;
            }

            //display all available structure management operations
            String[] options = {
                "Add Room",
                "Add Collection",
                "Add Container",
                "Rename Selected",
                "Remove Selected",
                "Cancel"
            };

            int action = JOptionPane.showOptionDialog(this, "Select an inventory structure operation.", "Manage Inventory Structure", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);

            if(action == 0) {
                //create a new room directly inside the laboratory
                String name = JOptionPane.showInputDialog(this, "Enter the name of the new room:", "Add Room", JOptionPane.QUESTION_MESSAGE);

                if(name == null) {
                    return;
                }

                controller.addRoom(member, name);

                JOptionPane.showMessageDialog(this, "Room successfully added.", "Add Room", JOptionPane.INFORMATION_MESSAGE);

            } else if(action == 1) {
                //create a new container collection inside an existing room
                ArrayList<Room> rooms = controller.getCurrentLab().getRooms();

                if(rooms.isEmpty()) {
                    throw new IllegalStateException( "No rooms exist. Create a room first.");
                }

                //build a dropdown containing every room
                JComboBox<String> roomSelection = new JComboBox<>();

                for(Room room : rooms) {
                    roomSelection.addItem(room.getName() + " (ID " + room.getRoomID() + ")");
                }

                //preselect the room selected in the tree, when possible
                Room preferredRoom = null;

                if(selected instanceof Room) {
                    preferredRoom = (Room) selected;
                } else if(selected instanceof ContainerCollection) {
                    preferredRoom = ((ContainerCollection) selected).getParentRoom();
                }

                if(preferredRoom != null && rooms.contains(preferredRoom)) {
                    roomSelection.setSelectedIndex(rooms.indexOf(preferredRoom));
                }

                JTextField collectionName = new JTextField();

                //show the parent room and collection name in one dialog
                JPanel form = new JPanel(new GridLayout(2, 2, 10, 10));

                form.add(new JLabel("Parent Room:"));
                form.add(roomSelection);

                form.add(new JLabel("Collection Name:"));
                form.add(collectionName);

                int choice = JOptionPane.showConfirmDialog(this, form, "Add Container Collection", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

                if(choice != JOptionPane.OK_OPTION) {
                    return;
                }

                //use the selected room as the collection's parent
                Room parentRoom = rooms.get(roomSelection.getSelectedIndex());

                controller.addContainerCollection(member,
                        parentRoom, collectionName.getText());

                JOptionPane.showMessageDialog(this, "Container collection successfully added.", "Add Collection", JOptionPane.INFORMATION_MESSAGE);

            } else if(action == 2) {
                //create a container inside a room or collection
                ArrayList<Object> parents = new ArrayList<>();
                JComboBox<String> parentSelection = new JComboBox<>();

                //build all valid parent locations
                for(Room room : controller.getCurrentLab().getRooms()) {
                    parents.add(room);

                    parentSelection.addItem( "Room: " + room.getPath() + " (ID " + room.getRoomID() + ")");

                    for(ContainerCollection collection : room.getCollections()) {
                        parents.add(collection);

                        parentSelection.addItem( "Collection: " + collection.getPath() + " (ID " + collection.getCollectionID() + ")");
                    }
                }

                if(parents.isEmpty()) {
                    throw new IllegalStateException( "No rooms exist. Create a room first.");
                }

                //preselect the location chosen in the tree, if possible
                Object preferredParent = selected;

                if(selected instanceof Container) {
                    Container container = (Container) selected;

                    if(container.getParentCollection() != null) {
                        preferredParent = container.getParentCollection();
                    } else {
                        preferredParent = container.getParentRoom();
                    }
                }

                int parentIndex = parents.indexOf(preferredParent);

                if(parentIndex >= 0) {
                    parentSelection.setSelectedIndex(parentIndex);
                }

                JTextField containerName = new JTextField();

                //show all available rooms and collections in a dropdown
                JPanel form = new JPanel(new GridLayout(2, 2, 10, 10));

                form.add(new JLabel("Storage Location:"));
                form.add(parentSelection);

                form.add(new JLabel("Container Name:"));
                form.add(containerName);

                int choice = JOptionPane.showConfirmDialog(this, form, "Add Container", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

                if(choice != JOptionPane.OK_OPTION) {
                    return;
                }

                //identify the actual selected parent object
                Object parent = parents.get(parentSelection.getSelectedIndex());

                if(parent instanceof Room) {
                    controller.addContainerToRoom(member, (Room) parent, containerName.getText());

                } else if(parent instanceof ContainerCollection) {
                    controller.addContainerToCollection(member, (ContainerCollection) parent, containerName.getText());
                }

                JOptionPane.showMessageDialog(this, "Container successfully added.", "Add Container", JOptionPane.INFORMATION_MESSAGE);

            } else if(action == 3) {
                //rename an existing container or container collection

                
                if(selected instanceof Room) {
                    //rename an existing room
                    Room room = (Room) selected;

                    String name = JOptionPane.showInputDialog(this, "Enter a new name for " + room.getName() + ":", room.getName());

                    if(name == null) {
                        return;
                    }

                    controller.renameRoom(member, room, name);

                    JOptionPane.showMessageDialog(this, "Room successfully renamed.", "Rename Room", JOptionPane.INFORMATION_MESSAGE);

                } else if(selected instanceof ContainerCollection) {
                    ContainerCollection collection = (ContainerCollection) selected;

                    String name = JOptionPane.showInputDialog(this, "Enter a new name for " + collection.getName() + ":", collection.getName());

                    if(name == null) {
                        return;
                    }

                    controller.renameContainerCollection(member, collection, name);

                    JOptionPane.showMessageDialog(this, "Container collection successfully renamed.", "Rename Collection", JOptionPane.INFORMATION_MESSAGE);

                } else if(selected instanceof Container) {
                    Container container = (Container) selected;

                    String name = JOptionPane.showInputDialog(this, "Enter a new name for " + container.getName() + ":", container.getName());

                    if(name == null) {
                        return;
                    }

                    controller.renameContainer(member, container, name);

                    JOptionPane.showMessageDialog(this, "Container successfully renamed.", "Rename Container", JOptionPane.INFORMATION_MESSAGE);

                } else {
                    throw new IllegalArgumentException( "Select a room, container collection, or container to rename.");
                }

            
            } else if(action == 4) {
                //remove an existing empty room, collection, or container

                if(selected instanceof Room) {
                    //remove an existing empty room
                    Room room = (Room) selected;

                    if(!room.isEmpty()) {
                        throw new IllegalStateException( "This room contains containers or container collections. " + "Remove them before deleting the room.");
                    }

                    //request confirmation before deletion
                    int choice = JOptionPane.showConfirmDialog(this, "Remove this empty room?\n\n" + "Name: " + room.getName() + "\n" + "ID: " + room.getRoomID() + "\n" + "Location: " + room.getPath(), "Confirm Room Removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

                    if(choice != JOptionPane.YES_OPTION) {
                        return;
                    }

                    controller.removeRoom(member, room);

                    JOptionPane.showMessageDialog(this, "Room successfully removed.", "Remove Room", JOptionPane.INFORMATION_MESSAGE);

                } else if(selected instanceof ContainerCollection) {
                    ContainerCollection collection = (ContainerCollection) selected;

                    //collections must contain no containers before deletion
                    if(!collection.isEmpty()) {
                        throw new IllegalStateException( "This container collection contains containers. " + "Remove them before deleting the collection.");
                    }

                    int choice = JOptionPane.showConfirmDialog(this, "Remove this empty container collection?\n\n" + "Name: " + collection.getName() + "\n" + "ID: " + collection.getCollectionID() + "\n" + "Location: " + collection.getPath(), "Confirm Collection Removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

                    if(choice != JOptionPane.YES_OPTION) {
                        return;
                    }

                    controller.removeContainerCollection(member, collection);

                    JOptionPane.showMessageDialog(this, "Container collection successfully removed.", "Remove Collection", JOptionPane.INFORMATION_MESSAGE);

                } else if(selected instanceof Container) {
                    Container container = (Container) selected;

                    //containers must contain no items before deletion
                    if(!container.isEmpty()) {
                        throw new IllegalStateException( "This container contains inventory items. " + "Remove or relocate them before deleting it.");
                    }

                    int choice = JOptionPane.showConfirmDialog(this, "Remove this empty container?\n\n" + "Name: " + container.getName() + "\n" + "ID: " + container.getContainerID() + "\n" + "Location: " + container.getPath(), "Confirm Container Removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

                    if(choice != JOptionPane.YES_OPTION) {
                        return;
                    }

                    controller.removeContainer(member, container);

                    JOptionPane.showMessageDialog(this, "Container successfully removed.", "Remove Container", JOptionPane.INFORMATION_MESSAGE);

                } else {
                    throw new IllegalArgumentException( "Select a room, container collection, or container to remove.");
                }

            } else {
                //operation cancelled
                return;
            }

            //refresh the GUI after successful changes
            refresh(member, controller);

        } catch(IllegalArgumentException | IllegalStateException | SecurityException e) {

            JOptionPane.showMessageDialog(this, e.getMessage(), "Manage Inventory Structure", JOptionPane.ERROR_MESSAGE);
        }
    }


    //refresh the screen with the latest state of the inventory
    private void refresh(Member member, AppController controller) {
        dispose();
        new MainScreen(member, controller).setVisible(true);
    }

    private void addContainer(DefaultMutableTreeNode parent, Container container) {
        DefaultMutableTreeNode containerNode = node(container.getName(), container);
        parent.add(containerNode);
        for (Item item : container.getItems()) containerNode.add(node(item.getName(), item));
    }
    
    //create inventory tree nodes with the correct folder or file behavior
    private DefaultMutableTreeNode node(String label, Object object) {

        //rooms, collections, and containers are always expandable structures
        //even when they currently contain no children
        boolean allowsChildren = object instanceof Lab || object instanceof Room || object instanceof ContainerCollection || object instanceof Container;

        //individual inventory items cannot contain additional tree nodes
        return new DefaultMutableTreeNode(new InventoryNode(label, object), allowsChildren);
    }

    // Keep a reference to the underlying object so selecting an item opens its details.
    // The label is separate because the team's Item.toString currently returns a placeholder.
    private static class InventoryNode {
        private final String label;
        private final Object object;
        InventoryNode(String label, Object object) { this.label = label; this.object = object; }
        @Override public String toString() { return label; }
    }
}
