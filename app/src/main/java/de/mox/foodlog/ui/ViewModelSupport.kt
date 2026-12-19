package de.mox.foodlog.ui

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import de.mox.foodlog.AppContainer
import de.mox.foodlog.FoodLogApp

fun CreationExtras.container(): AppContainer = (this[APPLICATION_KEY] as FoodLogApp).container
