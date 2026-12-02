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
import src.model.ReusableItem;

//Main inventory workspace for authenticated members and administrators.
public class MainScreen extends JFrame {
    private static final long serialVersionUID = 1L;

    public MainScreen(Member member, AppController controller) {
        setTitle("ULIMS - Inventory");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1150, 650);
        setMinimumSize(new Dimension(850, 480));
        setLocationRelativeTo(null);

        // Show the logged-in identity and role so access differences are visible.
        String role = controller.hasAdminPermission(member) ? "Administrator" : "Member";
        JLabel heading = new JLabel(controller.getCurrentLab().getName() + " | " + role
                + " | " + member.getStudentID()
                + (controller.isDemoMode() ? " | SAMPLE INVENTORY MODE" : ""));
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
                message = "Check in " + reusable.getName() + "?\n\n"
                        + "ID: " + reusable.getItemID() + "\n"
                        + "Currently checked out to: " + reusable.getHolderID();
            } else {
                action = "Check Out";
                message = "Check out " + reusable.getName() + "?\n\n"
                        + "ID: " + reusable.getItemID() + "\n"
                        + "Student ID: " + member.getStudentID();
            }

            //request confirmation before proceeding
            int choice = JOptionPane.showConfirmDialog(this, message, action,
                    JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);

            if(choice != JOptionPane.YES_OPTION) {
                return;
            }

            //perform the operation using the existing controller methods
            try {
                if(checkedOut) {
                    controller.checkInItem(member, reusable);

                    JOptionPane.showMessageDialog(this,
                            reusable.getName() + " was successfully checked in.",
                            "Check In", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    controller.checkOutItem(member, reusable);

                    JOptionPane.showMessageDialog(this,
                            reusable.getName() + " was successfully checked out to "
                            + member.getStudentID() + ".",
                            "Check Out", JOptionPane.INFORMATION_MESSAGE);
                }

                //refresh the GUI to display the updated availability
                refresh(member, controller);

            } catch(IllegalArgumentException | IllegalStateException | SecurityException e) {
                //notify the user if the operation cannot be completed
                JOptionPane.showMessageDialog(this, e.getMessage(),
                        action, JOptionPane.ERROR_MESSAGE);
            }
        });

        JTree tree = new JTree(buildTree(controller.getCurrentLab()));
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
        // Expand the hierarchy tree
        for (int index = 0; index < tree.getRowCount(); index++) tree.expandRow(index);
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
            JButton manageContainersButton = new JButton("Manage Containers");

            manageContainersButton.addActionListener(event -> {
                manageContainers(member, controller, tree);
            });

            controls.add(manageContainersButton);

        }

        JButton logout = new JButton("Logout");
        logout.addActionListener(event -> {
            // Dispose child windows so admin previews cannot stay open after logout.
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                if (window != this && (window instanceof UserManagementScreen
                        || window instanceof ChangeLogScreen)) window.dispose();
            }
            dispose();
            SwingUtilities.invokeLater(() -> new LoginScreen(controller).setVisible(true));
        });
        controls.add(logout);
        JPanel header = new JPanel(new BorderLayout());
        header.add(heading, BorderLayout.NORTH);
        header.add(controls, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JLabel footer = new JLabel("  Inventory items: " + controller.getAllItems().size()
                + (controller.isDemoMode() ? " (temporary sample data; not saved)" : ""));
        footer.setBorder(BorderFactory.createEmptyBorder(6, 6, 8, 6));
        add(footer, BorderLayout.SOUTH);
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
                controller.addConsumableItem(member, selectedContainer, itemName.getText(),
                        itemDescription.getText(), quantity, (String) itemUnit.getSelectedItem(), threshold);

            } else {
                //create the reusable item using AppController
                controller.addReusableItem(member, selectedContainer, itemName.getText(),
                        itemDescription.getText());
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

    //R10.2: The system shall provide a container management interface that allows Administrators to add, modify, and remove containers.
    //R10.6: The system shall allow Administrators to select existing containers for removal.
    private void manageContainers(Member member, AppController controller, JTree tree) {
        try {
            //verify that the user has administrator permissions
            controller.requireAdmin(member);

            //retrieve the selected object from the inventory tree
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();

            if(node == null || !(node.getUserObject() instanceof InventoryNode)) {
                throw new IllegalArgumentException("Select a room, collection, or container from the inventory tree first.");
            }

            Object selected = ((InventoryNode) node.getUserObject()).object;

            //display available container management options
            String[] options = {"Add Container", "Rename Container", "Remove Container", "Cancel"};

            int action = JOptionPane.showOptionDialog(this,
                    "Select the desired operation.\n\n"
                    + "Add Container: Select a room or collection.\n"
                    + "Rename Container: Select an existing container.\n"
                    + "Remove Container: Select an existing empty container.",
                    "Manage Containers",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null, options, options[0]);

            if(action == 0) {
                //R10.3: Allow Administrators to create containers within the existing lab structure.

                //verify that the selected parent is a room or collection
                if(!(selected instanceof Room) && !(selected instanceof ContainerCollection)) {
                    throw new IllegalArgumentException("Select a room or container collection before adding a container.");
                }

                //prompt for the new container name
                String name = JOptionPane.showInputDialog(this,
                        "Enter the name of the new container:",
                        "Add Container", JOptionPane.QUESTION_MESSAGE);

                if(name == null) {
                    return; //operation cancelled
                }

                //create the container within the selected parent
                if(selected instanceof Room) {
                    controller.addContainerToRoom(member, (Room) selected, name);
                } else {
                    controller.addContainerToCollection(member, (ContainerCollection) selected, name);
                }

                //R10.14: Display confirmation when a container is successfully added.
                JOptionPane.showMessageDialog(this,
                        "Container successfully added.",
                        "Manage Containers", JOptionPane.INFORMATION_MESSAGE);

            } else if(action == 1) {
                //R10.5: Allow Administrators to modify existing container information.

                if(!(selected instanceof Container)) {
                    throw new IllegalArgumentException("Select an existing container to rename.");
                }

                Container container = (Container) selected;

                //prompt the administrator for a new name
                String name = JOptionPane.showInputDialog(this,
                        "Enter a new name for " + container.getName() + ":",
                        container.getName());

                if(name == null) {
                    return; //operation cancelled
                }

                //rename the container using the controller
                controller.renameContainer(member, container, name);

                //R10.15: Display confirmation when a container is successfully modified.
                JOptionPane.showMessageDialog(this,
                        "Container successfully renamed.",
                        "Manage Containers", JOptionPane.INFORMATION_MESSAGE);

            } else if(action == 2) {
                //R10.7: Verify that the selected container is empty before removal.
                //R10.8: Prevent deletion of containers that contain inventory items.

                if(!(selected instanceof Container)) {
                    throw new IllegalArgumentException("Select an existing container to remove.");
                }

                Container container = (Container) selected;

                //prevent deletion of nonempty containers
                if(!container.isEmpty()) {
                    throw new IllegalStateException("This container contains inventory items. Move or remove them before deleting the container.");
                }

                //R10.10: Request confirmation before removing an empty container.
                int choice = JOptionPane.showConfirmDialog(this,
                        "Are you sure you want to remove this empty container?\n\n"
                        + "Name: " + container.getName() + "\n"
                        + "ID: " + container.getContainerID() + "\n"
                        + "Location: " + container.getPath(),
                        "Confirm Container Removal",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.WARNING_MESSAGE);

                if(choice != JOptionPane.YES_OPTION) {
                    return; //operation cancelled
                }

                //remove the container using the controller
                controller.removeContainer(member, container);

                //R10.16: Display confirmation when a container is successfully removed.
                JOptionPane.showMessageDialog(this,
                        "Container successfully removed.",
                        "Manage Containers", JOptionPane.INFORMATION_MESSAGE);

            } else {
                return; //operation cancelled
            }

            //refresh the inventory tree after a successful change
            refresh(member, controller);

        } catch(IllegalArgumentException | IllegalStateException | SecurityException e) {
            //R10.17: Notify the Administrator when a container management action is invalid.
            JOptionPane.showMessageDialog(this, e.getMessage(),
                    "Manage Containers", JOptionPane.ERROR_MESSAGE);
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

    private DefaultMutableTreeNode node(String label, Object object) {
        return new DefaultMutableTreeNode(new InventoryNode(label, object));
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
