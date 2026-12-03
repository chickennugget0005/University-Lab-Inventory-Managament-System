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
import javax.swing.tree.TreePath;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.AbstractAction;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.Icon;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.KeyEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.Enumeration;
import java.util.List;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

//Main inventory workspace for authenticated members and administrators.
public class MainScreen extends JFrame {
    private static final long serialVersionUID = 1L;

    //Keep the same window and its tree alive after inventory changes.
    private JTree tree;
    private ItemDetailPanel detailPanel;
    private JLabel footer;
    private JPanel controls;
    private JTextField searchField;
    private JPopupMenu searchPopup;
    private DefaultListModel<Item> searchMatches;
    private JList<Item> searchResults;
    private final AppController inventoryController;

    public MainScreen(Member member, AppController controller) {
        this.inventoryController = controller;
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
        detailPanel = new ItemDetailPanel();

        //Two separate quantity actions for consumable inventory items.
        detailPanel.addQuantityChangeListeners(
                event -> changeItemQuantity(member, controller, true),
                event -> changeItemQuantity(member, controller, false));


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

        //Hide Swing's standard left-side disclosure controls.
        //Draw a chevron immediately after each room, collection, and container label.
        UIManager.put("Tree.expandedIcon", new HiddenTreeIcon());
        UIManager.put("Tree.collapsedIcon", new HiddenTreeIcon());

        tree = new JTree(new DefaultTreeModel(buildTree(controller.getCurrentLab()), true)) {
            @Override
            public Dimension getPreferredSize() {
                //Leave space after the longest label for its adjacent chevron.
                Dimension preferred = super.getPreferredSize();
                return new Dimension(preferred.width + 52, preferred.height);
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);

                //Place each chevron directly after its rendered label, not at
                //the far right of the tree pane.
                Rectangle visible = getVisibleRect();
                if(visible.width <= 0) return;

                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND));
                    for(int row = 0; row < getRowCount(); row++) {
                        TreePath path = getPathForRow(row);
                        if(path == null) continue;

                        Rectangle bounds = getPathBounds(path);
                        if(bounds == null || bounds.y + bounds.height < visible.y
                                || bounds.y > visible.y + visible.height) continue;

                        DefaultMutableTreeNode node =
                                (DefaultMutableTreeNode) path.getLastPathComponent();
                        if(!(node.getUserObject() instanceof InventoryNode)) continue;

                        Object object = ((InventoryNode) node.getUserObject()).object;
                        if(!(object instanceof Room)
                                && !(object instanceof ContainerCollection)
                                && !(object instanceof Container)) continue;

                        //The row bounds include the folder icon and name.
                        //Add a small gap so the chevron sits just to the right.
                        int x = bounds.x + bounds.width + 26;
                        int y = bounds.y + bounds.height / 2;

                        //A dedicated, easily recognized touch target.
                        Color background = UIManager.getColor("Tree.background");
                        if(background == null) background = Color.WHITE;
                        g.setColor(background);
                        g.fillRoundRect(x - 17, y - 15, 34, 30, 8, 8);
                        g.setColor(new Color(125, 135, 150));
                        g.drawRoundRect(x - 17, y - 15, 34, 30, 8, 8);

                        Color foreground = UIManager.getColor("Tree.textForeground");
                        g.setColor(foreground == null ? Color.DARK_GRAY : foreground);
                        //Closed: V (down). Open: inverted V (up).
                        if(isExpanded(path)) {
                            g.drawLine(x - 8, y + 4, x, y - 4);
                            g.drawLine(x, y - 4, x + 8, y + 4);
                        } else {
                            g.drawLine(x - 8, y - 4, x, y + 4);
                            g.drawLine(x, y + 4, x + 8, y - 4);
                        }
                    }
                } finally {
                    g.dispose();
                }
            }
        };
        //The laboratory name is displayed as a fixed heading instead of a node.
        tree.setRootVisible(false);
        tree.setShowsRootHandles(false);
        tree.setToggleClickCount(0);
        tree.setRowHeight(40);
        tree.setFont(new Font("SansSerif", Font.PLAIN, 17));

        tree.addTreeSelectionListener(event -> {
            Object selected = selectedTreeObject();
            if(selected instanceof Item) {
                detailPanel.setItem((Item) selected);
            } else {
                detailPanel.clear();
            }
        });

        //A single tap on a structural label or its adjacent chevron
        //expands/collapses that room, collection, or container.
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if(event.getClickCount() != 1 || !SwingUtilities.isLeftMouseButton(event)) return;

                //Use the row's Y-position to include the chevron located
                //immediately after the tree label.
                int row = tree.getClosestRowForLocation(0, event.getY());
                if(row < 0) return;
                Rectangle bounds = tree.getRowBounds(row);
                if(bounds == null || event.getY() < bounds.y
                        || event.getY() >= bounds.y + bounds.height) return;

                //Only the label and the chevron beside it are clickable.
                //Tapping empty space farther right does not toggle the folder.
                if(event.getX() < bounds.x
                        || event.getX() > bounds.x + bounds.width + 45) return;

                TreePath path = tree.getPathForRow(row);
                if(path == null) return;
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                if(!(node.getUserObject() instanceof InventoryNode)) return;
                Object object = ((InventoryNode) node.getUserObject()).object;
                if(object instanceof Room || object instanceof ContainerCollection || object instanceof Container) {
                    tree.setSelectionPath(path);
                    if(tree.isExpanded(path)) tree.collapsePath(path);
                    else tree.expandPath(path);
                    tree.repaint();
                }
            }
        });

        //Keep the invisible root expanded so rooms are visible but initially closed.
        tree.expandPath(new TreePath(((DefaultMutableTreeNode)
                tree.getModel().getRoot()).getPath()));
        JPanel treePanel = new JPanel(new BorderLayout());
        treePanel.setBorder(BorderFactory.createTitledBorder("Laboratory Structure"));
        JLabel labName = new JLabel(controller.getCurrentLab().getName());
        labName.setFont(new Font("SansSerif", Font.BOLD, 17));
        labName.setBorder(BorderFactory.createEmptyBorder(7, 12, 9, 12));
        treePanel.add(labName, BorderLayout.NORTH);
        treePanel.add(new JScrollPane(tree), BorderLayout.CENTER);
        treePanel.setPreferredSize(new Dimension(280, 400));

        //Search lives in the toolbar, freeing this space for the tree and item details.
        JSplitPane body = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treePanel, detailPanel);
        body.setResizeWeight(0.45);
        add(body, BorderLayout.CENTER);

        controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));

        //R6.1: The system shall display the add-item interface when an authorized User selects the add-item function.
        JButton addItem = new JButton("Add Item");
        addItem.addActionListener(event -> {
            addItem(member, controller);
        });
        controls.add(addItem);

        //Keep Add Item and Remove Item adjacent for administrators.
        if(controller.hasAdminPermission(member)) {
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

        }

        //Compact toolbar search with live results shown underneath the field.
        installToolbarSearch();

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

        footer = new JLabel("  Inventory items: " + controller.getAllItems().size() + (controller.isDemoMode() ? " (temporary sample data; not saved)" : ""));
        footer.setBorder(BorderFactory.createEmptyBorder(6, 6, 8, 6));
        add(footer, BorderLayout.SOUTH);

        //maximize the inventory window after it becomes visible
        SwingUtilities.invokeLater(() -> {
            setExtendedState(JFrame.MAXIMIZED_BOTH);
        });

    }

    //Build the hierarchy. Empty placeholders allow a disclosure control even for empty folders.
    private DefaultMutableTreeNode buildTree(Lab lab) {
        DefaultMutableTreeNode root = node(lab.getName(), lab);
        for(Room room : lab.getRooms()) {
            DefaultMutableTreeNode roomNode = node(room.getName(), room);
            root.add(roomNode);
            for(ContainerCollection collection : room.getCollections()) {
                DefaultMutableTreeNode collectionNode = node(collection.getName(), collection);
                roomNode.add(collectionNode);
                for(Container container : collection.getContainers()) addContainer(collectionNode, container);
                if(collectionNode.getChildCount() == 0) {
                    collectionNode.add(node("(No containers)", null));
                }
            }
            for(Container container : room.getContainers()) addContainer(roomNode, container);
            if(roomNode.getChildCount() == 0) {
                roomNode.add(node("(Empty room)", null));
            }
        }
        if(root.getChildCount() == 0) root.add(node("(No rooms)", null));
        return root;
    }

    private static String formatQuantity(double quantity) {
        return java.math.BigDecimal.valueOf(quantity).stripTrailingZeros().toPlainString();
    }

    //R5: Let members add or remove consumable quantities without signed input.
    private void changeItemQuantity(Member member, AppController controller, boolean adding) {
        Item selected = detailPanel.getItem();
        if(!(selected instanceof ConsumableItem)) {
            return;
        }

        ConsumableItem item = (ConsumableItem) selected;
        String unit = item.getUnit() == null ? "" : item.getUnit().trim();
        boolean wholeNumberUnit = unit.equalsIgnoreCase("pieces")
                || unit.equalsIgnoreCase("tips")
                || unit.equalsIgnoreCase("units");

        String action = adding ? "Add Quantity" : "Remove Quantity";
        JTextField amountField = new JTextField(12);

        JPanel form = new JPanel(new GridLayout(3, 1, 0, 8));
        form.add(new JLabel("Current stock: " + formatQuantity(item.getQuantity()) + " " + unit));
        form.add(new JLabel("Quantity to " + (adding ? "add" : "remove") + " (" + unit + ")"
                + (wholeNumberUnit ? " — whole numbers only:" : " — decimals allowed:")));
        form.add(amountField);

        int choice = JOptionPane.showConfirmDialog(this, form, action + " — " + item.getName(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if(choice != JOptionPane.OK_OPTION) {
            return;
        }

        try {
            double quantity = Double.parseDouble(amountField.getText().trim());
            if(!Double.isFinite(quantity) || quantity <= 0) {
                throw new IllegalArgumentException("Enter a number greater than zero.");
            }
            if(wholeNumberUnit && quantity != Math.floor(quantity)) {
                throw new IllegalArgumentException(
                        "This item is measured in " + unit + ". Enter a whole number, not a decimal.");
            }
            if(!adding && quantity > item.getQuantity()) {
                throw new IllegalArgumentException("Only " + formatQuantity(item.getQuantity()) + " "
                        + unit + " are available. You cannot remove more than is in stock.");
            }

            //AppController applies the same unit and stock validation.
            boolean lowStock = controller.changeQuantity(member, item,
                    adding ? quantity : -quantity);

            String message = "Successfully " + (adding ? "added " : "removed ")
                    + formatQuantity(quantity) + " " + unit + ".\n\nNew quantity: "
                    + formatQuantity(item.getQuantity()) + " " + unit + ".";
            if(lowStock) {
                message += "\n\nLOW STOCK: at or below the threshold of "
                        + formatQuantity(item.getLowStockThreshold()) + " " + unit + ".";
            }
            JOptionPane.showMessageDialog(this, message, action, JOptionPane.INFORMATION_MESSAGE);
            refresh(member, controller);

        } catch(NumberFormatException ex) {
            JOptionPane.showMessageDialog(this,
                    wholeNumberUnit ? "Enter a valid whole number." : "Enter a valid number.",
                    action, JOptionPane.ERROR_MESSAGE);
        } catch(IllegalArgumentException | IllegalStateException | SecurityException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), action,
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    //R6.1: The system shall display the add-item interface when an authorized User selects the add-item function.
    //R6.2: The system shall allow Users to enter the required information for a new inventory item.
    //R6.3: The system shall prompt Users to select an existing container as the item's storage location.
    //R6.4: The system shall prompt Users to enter an initial quantity for the new item.
    //R6.5: The system shall provide a unit field next to the quantity field for entering a unit of measurement.
    //R6.8: The system shall allow Users to establish an optional low-stock threshold when adding an item.
    private void addItem(Member member, AppController controller) {
        //Select the destination directly in the tree before adding an item.
        Object selected = selectedTreeObject();
        if(!(selected instanceof Container)) {
            JOptionPane.showMessageDialog(this,
                    "Select a container in the inventory tree, then press Add Item.",
                    "Add Item", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Container selectedContainer = (Container) selected;

        //initialize item information fields
        JComboBox<String> itemType = new JComboBox<>(new String[]{"Consumable", "Reusable"});
        JTextField itemName = new JTextField();
        JTextField itemDescription = new JTextField();

        //The destination is the container already selected in the tree.
        JLabel selectedLocation = new JLabel(selectedContainer.getPath());
        selectedLocation.setToolTipText(selectedContainer.getPath());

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
        form.add(selectedLocation);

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


    //Keep the same window, restore expanded folders by stable object IDs,
    //and restore selection after updating the model.
    private void refresh(Member member, AppController controller) {
        Set<String> expandedKeys = new HashSet<>();
        String selectedKey = objectKey(selectedTreeObject());
        DefaultMutableTreeNode oldRoot = (DefaultMutableTreeNode) tree.getModel().getRoot();
        Enumeration<?> oldNodes = oldRoot.preorderEnumeration();
        while(oldNodes.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) oldNodes.nextElement();
            TreePath path = new TreePath(node.getPath());
            if(tree.isExpanded(path)) {
                expandedKeys.add(objectKey(((InventoryNode) node.getUserObject()).object));
            }
        }

        DefaultMutableTreeNode newRoot = buildTree(controller.getCurrentLab());
        tree.setModel(new DefaultTreeModel(newRoot, true));
        tree.expandPath(new TreePath(newRoot.getPath()));
        TreePath selectedPath = null;
        Enumeration<?> newNodes = newRoot.preorderEnumeration();
        while(newNodes.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) newNodes.nextElement();
            String key = objectKey(((InventoryNode) node.getUserObject()).object);
            TreePath path = new TreePath(node.getPath());
            if(expandedKeys.contains(key)) tree.expandPath(path);
            if(selectedKey != null && selectedKey.equals(key)) selectedPath = path;
        }
        if(selectedPath != null) {
            tree.setSelectionPath(selectedPath);
            Object value = ((InventoryNode) ((DefaultMutableTreeNode)
                    selectedPath.getLastPathComponent()).getUserObject()).object;
            if(value instanceof Item) detailPanel.setItem((Item) value);
            else detailPanel.clear();
        } else {
            tree.clearSelection();
            detailPanel.clear();
        }
        footer.setText("  Inventory items: " + controller.getAllItems().size()
                + (controller.isDemoMode() ? " (temporary sample data; not saved)" : ""));
        tree.revalidate();
        tree.repaint();
    }

    private Object selectedTreeObject() {
        if(tree == null) return null;
        DefaultMutableTreeNode selected = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if(selected != null && selected.getUserObject() instanceof InventoryNode) {
            return ((InventoryNode) selected.getUserObject()).object;
        }
        return null;
    }

    //Stable keys survive renames and reconstructed tree nodes.
    private String objectKey(Object object) {
        if(object instanceof Lab) return "LAB";
        if(object instanceof Room) return "ROOM:" + ((Room) object).getRoomID();
        if(object instanceof ContainerCollection) return "COLLECTION:" + ((ContainerCollection) object).getCollectionID();
        if(object instanceof Container) return "CONTAINER:" + ((Container) object).getContainerID();
        if(object instanceof Item) return "ITEM:" + ((Item) object).getItemID();
        return null;
    }

    //Install a compact search field. The permanent SearchPanel is no longer needed.
    private void installToolbarSearch() {
        JButton searchButton = new JButton("Search");
        searchField = new JTextField(17);
        searchField.setVisible(false);
        searchPopup = new JPopupMenu();
        searchPopup.setFocusable(false);
        searchMatches = new DefaultListModel<>();
        searchResults = new JList<>(searchMatches);
        searchResults.setVisibleRowCount(7);
        searchResults.setFixedCellHeight(35);
        searchResults.setFont(new Font("SansSerif", Font.PLAIN, 16));
        searchResults.setFocusable(false);
        searchResults.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if(value instanceof Item) {
                    Item item = (Item) value;
                    setText(item.getName() + " — " + item.getPath());
                    setToolTipText(item.getPath());
                }
                return this;
            }
        });
        searchResults.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent event) {
                int index = searchResults.locationToIndex(event.getPoint());
                if(index >= 0 && searchResults.getCellBounds(index, index).contains(event.getPoint())) {
                    chooseSearchItem(searchMatches.get(index));
                }
            }
        });

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateSearchSuggestions(); }
            @Override public void removeUpdate(DocumentEvent e) { updateSearchSuggestions(); }
            @Override public void changedUpdate(DocumentEvent e) { updateSearchSuggestions(); }
        });
        //Keyboard support as well as touch support.
        searchField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "nextSearchResult");
        searchField.getActionMap().put("nextSearchResult", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if(!searchMatches.isEmpty()) {
                    int next = Math.min(searchResults.getSelectedIndex() + 1, searchMatches.size() - 1);
                    searchResults.setSelectedIndex(next);
                    searchResults.ensureIndexIsVisible(next);
                }
            }
        });
        searchField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "previousSearchResult");
        searchField.getActionMap().put("previousSearchResult", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if(!searchMatches.isEmpty()) {
                    int previous = Math.max(0, searchResults.getSelectedIndex() - 1);
                    searchResults.setSelectedIndex(previous);
                    searchResults.ensureIndexIsVisible(previous);
                }
            }
        });
        searchField.addActionListener(event -> {
            if(!searchMatches.isEmpty()) {
                int index = Math.max(0, searchResults.getSelectedIndex());
                chooseSearchItem(searchMatches.get(index));
            }
        });
        searchField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeSearch");
        searchField.getActionMap().put("closeSearch", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { closeSearch(); }
        });
        searchButton.addActionListener(event -> {
            if(searchField.isVisible()) {
                closeSearch();
            } else {
                searchField.setVisible(true);
                controls.revalidate();
                controls.repaint();
                searchField.requestFocusInWindow();
            }
        });
        controls.add(searchButton);
        controls.add(searchField);
    }

    private void updateSearchSuggestions() {
        if(!searchField.isVisible()) return;
        String query = searchField.getText().trim();
        searchPopup.setVisible(false);
        searchPopup.removeAll();
        searchMatches.clear();
        if(query.isEmpty()) return;

        List<Item> matches;
        try {
            matches = inventoryController.searchItems(query);
        } catch(RuntimeException error) {
            JLabel message = new JLabel("Search could not be completed.");
            message.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            searchPopup.add(message);
            searchPopup.show(searchField, 0, searchField.getHeight());
            return;
        }
        if(matches.isEmpty()) {
            JLabel message = new JLabel("No items match that name or location.");
            message.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            searchPopup.add(message);
        } else {
            for(Item item : matches) searchMatches.addElement(item);
            searchResults.setSelectedIndex(0);
            JScrollPane scroll = new JScrollPane(searchResults);
            scroll.setPreferredSize(new Dimension(470, Math.min(matches.size(), 7) * 35 + 8));
            searchPopup.add(scroll);
        }
        searchPopup.show(searchField, 0, searchField.getHeight());
        searchField.requestFocusInWindow();
    }

    private void chooseSearchItem(Item item) {
        if(item == null) return;
        closeSearch();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        Enumeration<?> nodes = root.preorderEnumeration();
        while(nodes.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) nodes.nextElement();
            Object object = ((InventoryNode) node.getUserObject()).object;
            if(object instanceof Item && ((Item) object).getItemID() == item.getItemID()) {
                TreePath path = new TreePath(node.getPath());
                tree.expandPath(path.getParentPath());
                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
                detailPanel.setItem((Item) object);
                return;
            }
        }
        JOptionPane.showMessageDialog(this, "That item is no longer available in the inventory.",
                "Search Inventory", JOptionPane.INFORMATION_MESSAGE);
    }

    private void closeSearch() {
        searchPopup.setVisible(false);
        searchField.setText("");
        searchField.setVisible(false);
        controls.revalidate();
        controls.repaint();
    }

    //Suppress Swing's native left-side +/- icons without changing folder/item icons.
    private static class HiddenTreeIcon implements Icon {
        @Override public int getIconWidth() { return 0; }
        @Override public int getIconHeight() { return 0; }
        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            //Expansion controls are painted immediately after each folder label.
        }
    }

    private void addContainer(DefaultMutableTreeNode parent, Container container) {
        DefaultMutableTreeNode containerNode = node(container.getName(), container);
        parent.add(containerNode);
        for (Item item : container.getItems()) containerNode.add(node(item.getName(), item));
        if(containerNode.getChildCount() == 0) {
            containerNode.add(node("(No items)", null));
        }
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
